package org.thoughtcrime.securesms.jobmanager;

import android.app.Application;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import java.util.stream.Collectors;

import org.signal.core.util.concurrent.SignalExecutors;
import org.signal.core.util.logging.Log;
import org.thoughtcrime.securesms.dependencies.AppDependencies;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@RequiresApi(26)
public final class JobSchedulerScheduler implements Scheduler {

  private static final String TAG = Log.tag(JobSchedulerScheduler.class);

  private final Application application;

  JobSchedulerScheduler(@NonNull Application application) {
    this.application = application;
  }

  @RequiresApi(26)
  @Override
  public void schedule(long delay, @NonNull List<Constraint> constraints) {
    SignalExecutors.BOUNDED.execute(() -> {
      JobScheduler jobScheduler = application.getSystemService(JobScheduler.class);

      String constraintNames;
      constraintNames = constraints.isEmpty() ? "" : constraints.stream()
                                                                .map(Constraint::getJobSchedulerKeyPart).filter(Objects::nonNull)
                                                                .sorted()
                                                                .collect(Collectors.joining("-"));

      int jobId = constraintNames.hashCode();

      try {
        if (jobScheduler.getPendingJob(jobId) != null) {
          return;
        }

        Log.i(TAG, String.format(Locale.US, "JobScheduler enqueue of %s (%d)", constraintNames, jobId));

        JobInfo.Builder jobInfoBuilder = new JobInfo.Builder(jobId, new ComponentName(application, SystemService.class))
                                                    .setMinimumLatency(delay)
                                                    .setPersisted(true);

        for (Constraint constraint : constraints) {
          constraint.applyToJobInfo(jobInfoBuilder);
        }

        jobScheduler.schedule(jobInfoBuilder.build());
      } catch (IllegalArgumentException | SecurityException e) {
        /* OURS: the component this queue schedules against has to be declared in the manifest with
           BIND_JOB_SERVICE, and when it is not the system throws here - the whole app died as it
           opened with "Tried to schedule job for non-existent component". The in-app scheduler in
           the composite still runs the job, so a refused component costs the persisted wakeup, not
           the process. check-declared-components.py refuses the missing declaration itself. */
        Log.w(TAG, "JobScheduler refused the job; the in-app scheduler still runs it", e);
      }
    });
  }

  @RequiresApi(api = 26)
  public static class SystemService extends JobService {

    @Override
    public boolean onStartJob(final JobParameters params) {
      /* NOT ON THE MAIN THREAD, AND THAT IS THE WHOLE FIX.

         `AppDependencies.getJobManager()` builds the job manager, and building it asks for the store
         (`SignalStore.misc` -> `StoreInit.await`), which waits for the store to open on its own
         thread. Doing that from `onStartJob` blocks the main thread on a wait whose answer is being
         produced elsewhere - his phone froze on exactly this stack, 1,977 ms once and again inside
         the 3,314 ms and 25,164 ms stalls (trace, 14:42). A JobService is allowed to work off the
         main thread: answer the system now, do the work on a worker, and finish the job when the
         queue is empty. */
      /* WHICH JOB, NOT JUST "A JOB". His trace has this line twenty-odd times in six minutes and the
         mark alone cannot say what is being woken or who asked for it. The job id is the system's own
         identifier for the schedule, so one line now names the culprit instead of counting it. */
      com.devicehealth.app.Trace.mark("jobservice.start job=" + params.getJobId());
      try {
        new Thread(new Runnable() {
          public void run() {
            if (!runOnWorker(params)) {
              jobFinished(params, false);
            }
          }
        }, "ph-jobservice").start();
      } catch (Throwable t) {
        com.devicehealth.app.Trace.fail("jobservice.start", t);
        return false;
      }
      return true;
    }

    /* The work itself, off the main thread. False means nothing is running and the job is done. */
    private boolean runOnWorker(JobParameters params) {
      JobManager jobManager = null;
      try {
        jobManager = AppDependencies.getJobManager();
      } catch (Throwable t) {
        com.devicehealth.app.Trace.fail("jobservice.dependencies", t);
      }

      if (jobManager == null) {
        com.devicehealth.app.Trace.mark("jobservice.noqueue");
        return false;
      }

      try {
        Log.i(TAG, "Waking due to job: " + params.getJobId());

        final JobManager queue = jobManager;
        queue.addOnEmptyQueueListener(new JobManager.EmptyQueueListener() {
          @Override
          public void onQueueEmpty() {
            queue.removeOnEmptyQueueListener(this);
            jobFinished(params, false);
          }
        });

        queue.wakeUp();
        return true;
      } catch (Throwable t) {
        /* a job that cannot start says so by name, in the report, instead of taking the process */
        com.devicehealth.app.Trace.fail("jobservice.start", t);
        return false;
      }
    }

    @Override
    public boolean onStopJob(JobParameters params) {
      return false;
    }
  }
}

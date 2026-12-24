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
    public boolean onStartJob(JobParameters params) {
      JobManager jobManager = AppDependencies.getJobManager();

      Log.i(TAG, "Waking due to job: " + params.getJobId());

      jobManager.addOnEmptyQueueListener(new JobManager.EmptyQueueListener() {
        @Override
        public void onQueueEmpty() {
          jobManager.removeOnEmptyQueueListener(this);
          jobFinished(params, false);
        }
      });

      jobManager.wakeUp();

      return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
      return false;
    }
  }
}

/*
 * OURS. The media overview's state: one sort order and one layout choice, shared by the toolbar and
 * the pages.
 *
 * The ported activity asks for this through `getMediaOverviewViewModel(this)` and observes two
 * LiveData: the sort order and whether the list is the detail layout. Their version kept it in a
 * ViewModel with a saved-state handle; this one holds the same two values and survives rotation
 * because it is scoped to the activity, which is all the screen needs.
 */

package org.thoughtcrime.securesms.mediaoverview

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import org.thoughtcrime.securesms.database.MediaTable

class MediaOverviewViewModel : ViewModel() {

  private val sortOrder = MutableLiveData(MediaTable.Sorting.Newest)
  private val detailLayout = MutableLiveData(false)

  fun getSortOrder(): LiveData<MediaTable.Sorting> = sortOrder

  fun setSortOrder(sorting: MediaTable.Sorting) {
    if (sortOrder.value != sorting) sortOrder.value = sorting
  }

  fun getDetailLayout(): LiveData<Boolean> = detailLayout

  fun setDetailLayout(detail: Boolean) {
    if (detailLayout.value != detail) detailLayout.value = detail
  }

  companion object {

    /** The activity's own instance, so the toolbar and every page read the same two values. */
    @JvmStatic
    fun getMediaOverviewViewModel(activity: FragmentActivity): MediaOverviewViewModel {
      return ViewModelProvider(activity)[MediaOverviewViewModel::class.java]
    }
  }
}

package com.devicehealth.app

/*
 * OURS, not theirs.
 *
 * The host for their global search - the search across all conversations, not the bar inside one
 * conversation. Every pixel on it is theirs: their MainToolbar in its search mode (their field, their
 * clear button, their filter button), their ContactSearch list with their rows and their empty state,
 * and their SearchFilterBottomSheet. This file answers only what their own chat list
 * (ConversationListFragment) answers for them: it builds their ContactSearchViewModel with the same
 * arguments their fragment builds it with, hands their list the same configuration mapper, and routes
 * the toolbar callbacks and the filter sheet's result into it.
 *
 * Their screen is kept whole rather than narrowed to our single thread: the same sections, the same
 * query, the same filter. Our app has one conversation, so what it finds is that conversation's
 * messages - the screen itself is untouched.
 *
 * Their app opens search from the chat list's toolbar. Our chat lives in MainActivity's web page, so a
 * result opens MainActivity (that one thread) and closes this screen; that is the only behaviour here
 * that is ours rather than theirs.
 *
 * NOT COMPILED: this sandbox has no Android SDK. It is written against their sources at c05596c and
 * needs the layer underneath their search (their recipients, their database, their chat list rows)
 * before it can build.
 */

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.setFragmentResultListener
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bumptech.glide.Glide
import org.signal.core.models.recipients.RecipientId
import org.signal.core.ui.compose.theme.SignalTheme
import org.signal.remoteconfig.SelectionLimits
import org.thoughtcrime.securesms.chatlist.ChatListSearchConfiguration
import org.thoughtcrime.securesms.contacts.paged.ContactSearch
import org.thoughtcrime.securesms.contacts.paged.ContactSearchAdapter
import org.thoughtcrime.securesms.contacts.paged.ContactSearchCallbacks
import org.thoughtcrime.securesms.contacts.paged.ContactSearchData
import org.thoughtcrime.securesms.contacts.paged.ContactSearchPagedDataSourceRepository
import org.thoughtcrime.securesms.contacts.paged.ContactSearchRepository
import org.thoughtcrime.securesms.contacts.paged.ContactSearchViewModel
import org.thoughtcrime.securesms.conversationlist.ConversationListSearchAdapter
import org.thoughtcrime.securesms.conversationlist.ConversationListSearchModels
import org.thoughtcrime.securesms.main.MainToolbar
import org.thoughtcrime.securesms.main.MainToolbarCallback
import org.thoughtcrime.securesms.main.MainToolbarMode
import org.thoughtcrime.securesms.main.MainToolbarState
import org.thoughtcrime.securesms.search.SearchFilter
import org.thoughtcrime.securesms.search.SearchFilterBottomSheet
import org.thoughtcrime.securesms.search.SearchRepository

class GlobalSearchActivity : FragmentActivity() {

  private var activeFilter by mutableStateOf(SearchFilter.EMPTY)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    /* Their chat list listens for the filter sheet's result the same way
       (ConversationListFragment.initializeSearchFilterListener): apply replaces the filter, clear
       empties it. The author picker behind ACTION_SELECT_AUTHOR needs their contact picker, which is
       not ported; the sheet still reports the action and nothing changes until it is. */
    supportFragmentManager.setFragmentResultListener(SearchFilterBottomSheet.REQUEST_KEY, this) { _, result ->
      when (result.getString(SearchFilterBottomSheet.RESULT_ACTION, "")) {
        SearchFilterBottomSheet.ACTION_APPLY -> {
          val startDate = result.getLong(SearchFilterBottomSheet.RESULT_START_DATE, -1L)
          val endDate = result.getLong(SearchFilterBottomSheet.RESULT_END_DATE, -1L)
          val author = result.getString(SearchFilterBottomSheet.RESULT_AUTHOR_ID)?.toLongOrNull()

          activeFilter = SearchFilter(
            startDate = startDate.takeIf { it != -1L },
            endDate = endDate.takeIf { it != -1L },
            author = author?.let { RecipientId.from(it) }
          )
        }

        SearchFilterBottomSheet.ACTION_CLEAR -> activeFilter = SearchFilter.EMPTY
      }
    }

    setContent {
      /* Their app wraps every screen in their theme; so does the host, so their colours resolve. */
      SignalTheme {
        GlobalSearchScreen(
          filter = activeFilter,
          onOpenChat = {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
          },
          onClose = { finish() },
          onShowFilterSheet = {
            SearchFilterBottomSheet.show(
              supportFragmentManager,
              activeFilter.startDate,
              activeFilter.endDate,
              activeFilter.author
            )
          }
        )
      }
    }
  }
}

/**
 * Their search screen: their toolbar in search mode above their ContactSearch list. The ViewModel is
 * built with the arguments their ConversationListFragment passes it - no selection limits, single
 * select off, their chat-filter row repository, their search repository, their paged data source,
 * debounced query.
 */
@Composable
private fun GlobalSearchScreen(
  filter: SearchFilter,
  onOpenChat: () -> Unit,
  onClose: () -> Unit,
  onShowFilterSheet: () -> Unit
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val viewModel: ContactSearchViewModel = viewModel(
    factory = ContactSearchViewModel.Factory(
      selectionLimits = SelectionLimits.NO_LIMITS,
      isMultiSelect = false,
      repository = ContactSearchRepository(),
      performSafetyNumberChecks = false,
      arbitraryRepository = ConversationListSearchAdapter.ChatFilterRepository(),
      searchRepository = SearchRepository(context.getString(R.string.note_to_self)),
      contactSearchPagedDataSourceRepository = ContactSearchPagedDataSourceRepository(context),
      fixedContacts = emptySet(),
      debounceSearch = true
    )
  )

  var query by remember { mutableStateOf("") }

  /* Their chat list sets the query on every keystroke, trimmed (ConversationListFragment.onSearchQueryUpdated). */
  LaunchedEffect(query) {
    viewModel.setQuery(query.trim())
  }

  /* The sheet's result comes back to the activity; re-apply it here. */
  LaunchedEffect(filter) {
    viewModel.setSearchFilter(filter)
  }

  val toolbarCallback = remember(onClose, onShowFilterSheet) {
    object : MainToolbarCallback by MainToolbarCallback.Empty {
      override fun onSearchQueryUpdated(updated: String) {
        query = updated
      }

      override fun onCloseSearchClick() = onClose()

      override fun onSearchFilterClick() = onShowFilterSheet()
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    MainToolbar(
      state = MainToolbarState(
        mode = MainToolbarMode.SEARCH,
        searchQuery = query,
        hasActiveSearchFilter = !filter.isEmpty
      ),
      callback = toolbarCallback
    )

    ContactSearch(
      viewModel = viewModel,
      mapStateToConfiguration = ChatListSearchConfiguration::from,
      modifier = Modifier.weight(1f),
      displayOptions = ContactSearchAdapter.DisplayOptions(),
      callbacks = ContactSearchCallbacks.Simple(),
      additionalEntries = ConversationListSearchModels.composeEntries(
        onThreadClicked = { _: View, _: ContactSearchData.Thread, _: Boolean -> onOpenChat() },
        onThreadLongClicked = { _: View, _: ContactSearchData.Thread -> false },
        onMessageClicked = { _: View, _: ContactSearchData.Message, _: Boolean -> onOpenChat() },
        onGroupWithMembersClicked = { _: View, _: ContactSearchData.GroupWithMembers, _: Boolean -> onOpenChat() },
        onClearFilterClicked = { },
        lifecycleOwner = lifecycleOwner,
        requestManager = Glide.with(context)
      )
    )
  }
}

package org.signal.core.ui

/*
 * OURS, not theirs. Their build gets `by viewModel { ... }` from a module this slice does not carry,
 * and the ported screens call it in that exact shape:
 *
 *   private val viewModel: FindByViewModel by viewModel { FindByViewModel(mode) }
 *
 * So the contract is the call sites, not a module: a lazy view model built from a lambda, scoped to
 * the activity or fragment that asks for it. If a build turns up a different signature, this file is
 * the one to change.
 */

import androidx.activity.ComponentActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider

/** A view model for this activity, built by [initializer] the first time it is read. */
inline fun <reified VM : ViewModel> ComponentActivity.viewModel(
  noinline initializer: () -> VM
): Lazy<VM> = lazy { ViewModelProvider(this, factoryOf(initializer))[VM::class.java] }

/** A view model for this fragment, built by [initializer] the first time it is read. */
inline fun <reified VM : ViewModel> Fragment.viewModel(
  noinline initializer: () -> VM
): Lazy<VM> = lazy { ViewModelProvider(this, factoryOf(initializer))[VM::class.java] }

private fun <VM : ViewModel> factoryOf(initializer: () -> VM): ViewModelProvider.Factory =
  object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = initializer() as T
  }

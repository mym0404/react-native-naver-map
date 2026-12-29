package com.mjstudio.reactnativenavermap.util.view

import android.view.View
import android.view.ViewGroup

internal fun View.detachForReattachment() {
  val previousParent = parent as? ViewGroup ?: return
  previousParent.removeView(this)
  // A screen transition can retain the parent after removal, blocking addView.
  if (parent === previousParent) {
    previousParent.endViewTransition(this)
  }
}

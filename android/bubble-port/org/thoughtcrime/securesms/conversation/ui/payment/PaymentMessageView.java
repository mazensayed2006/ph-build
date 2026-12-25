package org.thoughtcrime.securesms.conversation.ui.payment;


/**
 * OURS. A stand-in for PaymentMessageView, which this tree does not carry.
 *
 * A layout names it, so the class has to exist for the build to get past inflation. The members
 * below are the ones the call sites use; nothing here draws anything.

 * Payments are not in this build at all, so this one is never inflated; it exists because a ported
 * layout still names it. */
public class PaymentMessageView extends android.widget.FrameLayout {

  public PaymentMessageView(android.content.Context context) { super(context); }

  public PaymentMessageView(android.content.Context context, android.util.AttributeSet attrs) { super(context, attrs); }

  public PaymentMessageView(android.content.Context context, android.util.AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
}

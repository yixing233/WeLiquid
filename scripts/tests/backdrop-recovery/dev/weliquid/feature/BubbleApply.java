package dev.weliquid.feature;

import android.view.View;
import android.view.ViewGroup;

final class BubbleApply {
    static final class PaymentCover extends ViewGroup { }
    static boolean isPaymentCover(View view) { return view instanceof PaymentCover; }
}

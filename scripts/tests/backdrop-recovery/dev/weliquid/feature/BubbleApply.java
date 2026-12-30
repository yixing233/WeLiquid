package dev.weliquid.feature;

import android.view.View;

final class BubbleApply {
    static boolean isPaymentCover(View view) {
        if (view.getId() != 0x7f090f51) return false;
        return (view.findViewById(0x7f0905a9) != null && view.findViewById(0x7f0905b6) != null)
                || (view.findViewById(0x7f0905cb) != null && view.findViewById(0x7f0905ce) != null);
    }
}

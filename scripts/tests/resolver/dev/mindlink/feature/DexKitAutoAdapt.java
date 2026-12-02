package dev.mindlink.feature;

final class DexKitAutoAdapt {
    static final DexKitAutoAdapt INSTANCE = new DexKitAutoAdapt();

    private DexKitAutoAdapt() {
    }

    boolean loadNative() {
        return false;
    }
}

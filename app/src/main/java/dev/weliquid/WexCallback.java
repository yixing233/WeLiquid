package dev.weliquid;

/** 回调接口，替代原 smali 中 Kotlin Function1（w3.c）。 */
public interface WexCallback {
    Object invoke(Object arg);
}

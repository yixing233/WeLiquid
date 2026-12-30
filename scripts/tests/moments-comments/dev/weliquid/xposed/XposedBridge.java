package dev.weliquid.xposed;
public final class XposedBridge {
 private static XC_MethodHook binding;
 public static void hookAllMethods(Class<?> type, String name, XC_MethodHook hook) { binding = hook; }
 public static void bind(android.widget.TextView view, CharSequence text) {
  XC_MethodHook.MethodHookParam p = new XC_MethodHook.MethodHookParam();
  p.thisObject=view; p.args=new Object[]{text,null};
  if(binding!=null) binding.beforeHookedMethod(p);
  view.setText((CharSequence)p.args[0]);
  if(binding!=null) binding.afterHookedMethod(p);
 }
}

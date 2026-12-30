package dev.weliquid.xposed;
public abstract class XC_MethodHook {
 protected void beforeHookedMethod(MethodHookParam p) {}
 protected void afterHookedMethod(MethodHookParam p) {}
 public static class MethodHookParam {
  public Object thisObject; public Object[] args;
  private final java.util.HashMap<String,Object> extra = new java.util.HashMap<>();
  public Object getObjectExtra(String key) { return extra.get(key); }
  public void setObjectExtra(String key,Object value) { extra.put(key,value); }
 }
}

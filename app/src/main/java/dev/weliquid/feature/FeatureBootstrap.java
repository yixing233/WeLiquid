package dev.weliquid.feature;

import android.content.Context;

import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.callbacks.XC_LoadPackage;

/** Single Java entry for features that share host services and lifecycle state. */
public final class FeatureBootstrap {
    private interface Initializer {
        void run() throws Throwable;
    }

    private static final String TAG = "WEX: 新功能启动: ";
    private static volatile boolean initialized;

    static boolean isInitialized() {
        return initialized;
    }

    private FeatureBootstrap() {
    }

    public static synchronized void init(final XC_LoadPackage.LoadPackageParam lpparam,
                                         final Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        start("宿主目标解析", new Initializer() {
            @Override public void run() { HostTargetResolver.initialize(lpparam, context); }
        });
        start("本人配置存储", new Initializer() {
            @Override public void run() { HostProfileBridge.initialize(); }
        });
        start("本人资料", new Initializer() {
            @Override public void run() { SelfProfile.initialize(context); }
        });
        ClassLoader loader = selectedHostLoader(lpparam);
        optional("contacts_search_only", "通讯录独立搜索", () -> ContactActions.search(loader));
        optional("profile_quick_remark", "个人主页快速备注", () -> ContactActions.remark(loader));
        optional("chat_album_sheet", "聊天窗半屏相册", () -> ChatAlbumSheet.init(loader));
        optional("moments_direct_album", "发朋友圈直接进相册", () -> directAlbum(loader));
        optional("moments_like_egg", "朋友圈点赞彩蛋",
                () -> MomentsLikes.init(context, loader, WexStore.INSTANCE.getBool("moments_like_confetti", false)));
        start("系统栏适配", new Initializer() {
            @Override public void run() { SystemBarsCoordinator.init(); }
        });
        start("数据库桥", new Initializer() {
            @Override
            public void run() {
                HostDatabaseBridge.initialize(lpparam, context);
            }
        });
        start("微信状态服务", new Initializer() {
            @Override public void run() { TextStatusBridge.init(); }
        });
        start("会话存储桥", new Initializer() {
            @Override
            public void run() {
                ConversationStorageBridge.initialize(lpparam, context);
            }
        });
        start("会话列表桥", new Initializer() {
            @Override
            public void run() {
                ConversationListBridge.initialize(lpparam);
            }
        });
        start("全局背景", new Initializer() {
            @Override
            public void run() {
                GlobalBackgroundFeature.init();
            }
        });
        start("首页壁纸", new Initializer() {
            @Override
            public void run() {
                HomeWallpaperFeature.init();
            }
        });
        start("首页底栏", new Initializer() {
            @Override
            public void run() {
                NavigationBarFeature.init(lpparam);
            }
        });
        start("首页侧栏", new Initializer() {
            @Override
            public void run() {
                HomeSidePanelFeature.init();
            }
        });
        start("悬浮顶栏", new Initializer() {
            @Override
            public void run() throws Throwable {
                FloatingChatHeaderFeature.init(selectedHostLoader(lpparam));
            }
        });
        start("悬浮输入栏", new Initializer() {
            @Override
            public void run() throws Throwable {
                FloatingChatFooterFeature.init(selectedHostLoader(lpparam));
            }
        });
        start("首页顶栏卡片", new Initializer() {
            @Override
            public void run() {
                HomeTopBarCards.init();
            }
        });
        start("朋友圈顶栏卡片", new Initializer() {
            @Override public void run() {
                MomentsTopBarCards.init(selectedHostLoader(lpparam));
            }
        });
        start("通用顶栏卡片", new Initializer() {
            @Override public void run() { NativeTopBarCards.init(); }
        });
        start("头像圆角", new Initializer() {
            @Override public void run() { AvatarCornerFeature.init(selectedHostLoader(lpparam)); }
        });
        start("连续消息头像", () -> ChatAvatarGrouping.init(selectedHostLoader(lpparam)));
        start("消息防撤回", () -> MessageRecall.init(selectedHostLoader(lpparam), context));
        start("回到最新消息", () -> ChatJumpToBottom.init(selectedHostLoader(lpparam)));
        start("左滑引用", SwipeQuote::init);
        start("通知快捷回复", () -> NotificationReply.init(selectedHostLoader(lpparam), context));
        start("加号菜单卡片", new Initializer() {
            @Override public void run() { PlusMenuCard.init(); }
        });
        start("消息菜单卡片", new Initializer() {
            @Override public void run() { MessageMenuCard.init(); }
        });
        start("列表卡片", () -> FeedCards.init(selectedHostLoader(lpparam)));
        start("删除确认与朋友圈玻璃", InteractionGlass::init);
        start("发现页卡片", new Initializer() {
            @Override public void run() { DiscoverPageCards.init(); }
        });
    }

    private static void optional(String key, String name, Initializer initializer) {
        if (WexStore.INSTANCE.getBool(key, false)) start(name, initializer);
    }

    private static void directAlbum(ClassLoader loader) throws ReflectiveOperationException {
        // Both timeline implementations check this key before opening the camera menu.
        var read = Class.forName("ih.a", false, loader).getDeclaredMethod("e", String.class, boolean.class);
        if (read.getReturnType() != boolean.class) return;
        XposedBridge.hookMethod(read, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if ("clicfg_sns_cancel_camera_sheet".equals(param.args[0])) param.setResult(true);
            }
        });
    }

    private static ClassLoader selectedHostLoader(XC_LoadPackage.LoadPackageParam load) {
        ClassLoader selected = HostTargetResolver.hostClassLoader();
        return selected != null ? selected : load == null ? null : load.classLoader;
    }

    private static void start(String name, Initializer initializer) {
        try {
            initializer.run();
            log(name + " 已初始化");
        } catch (Throwable error) {
            log(name + " 初始化失败 " + error.getClass().getSimpleName());
        }
    }

    private static void log(String message) {
        try {
            XposedBridge.log(TAG + message);
        } catch (Throwable ignored) {
        }
    }
}

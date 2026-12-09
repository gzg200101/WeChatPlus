package com.gzg200101.wechatplus;

import de.robv.android.xposed.AndroidAppHelper;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class WeChatPlusEntry implements IXposedHookLoadPackage {
    private static final String TARGET_PACKAGE = "com.tencent.mm";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!TARGET_PACKAGE.equals(lpparam.packageName)) return;
        XposedBridge.log("WeChatPlus: loaded into WeChat process; feature hooks are not installed yet.");
        LocalLog.append(AndroidAppHelper.currentApplication(), "微信进程已加载；当前版本尚未安装消息处理钩子。");
    }
}

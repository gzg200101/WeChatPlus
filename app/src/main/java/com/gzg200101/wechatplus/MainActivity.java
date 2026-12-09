package com.gzg200101.wechatplus;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        view.setText("WeChatPlus 0.1.0\n\n模块骨架已安装。\n当前版本仅验证 LSPosed 加载入口，尚未启用消息增强功能。");
        view.setTextSize(18);
        view.setPadding(32, 48, 32, 32);
        setContentView(view);
    }
}

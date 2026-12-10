package com.gzg200101.wechatplus;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout root;
    private TextView logsView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("wechatplus_settings", MODE_PRIVATE);
        showSettings();
    }

    private void showSettings() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(36, 36, 36, 36);

        TextView title = new TextView(this);
        title.setText("WeChatPlus 1.0\n消息增强设置");
        title.setTextSize(24);
        root.addView(title);

        TextView note = new TextView(this);
        note.setText("已接入微信 8.0.80（3202）文字/图片防撤回及本地撤回记录。消息精确时间通过 LSPosed 远程配置同步，开关变更后自动生效。");
        note.setTextSize(14);
        root.addView(note);

        addSwitch("文字消息防撤回", "text_recall");
        addSwitch("图片消息防撤回", "image_recall");
        addSwitch("朋友圈防撤回（含【已删除】标记）", "moments_recall");
        addSwitch("朋友圈广告过滤（实验）", "moments_ads");
        addSwitch("显示消息精确时间（气泡正下方）", "exact_time");
        addSwitch("时间显示到秒", "time_seconds");
        addSwitch("记录撤回消息", "recall_log");
        addSwitch("保存本地记录", "local_record");
        addSwitch("启用增强模块", "module_enabled");

        Button viewLogs = new Button(this);
        viewLogs.setText("查看本地记录");
        viewLogs.setOnClickListener(v -> showLogs());
        root.addView(viewLogs);

        Button clearLogs = new Button(this);
        clearLogs.setText("清空本地记录");
        clearLogs.setOnClickListener(v -> {
            getSharedPreferences("wechatplus_logs", MODE_PRIVATE).edit().clear().apply();
            showLogs();
        });
        root.addView(clearLogs);

        setContentView(root);
    }

    private void addSwitch(String label, String key) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextSize(17);
        sw.setPadding(0, 22, 0, 22);
        sw.setChecked(prefs.getBoolean(key, key.equals("module_enabled") || key.equals("local_record") || key.equals("recall_log") || key.equals("time_seconds")));
        sw.setOnCheckedChangeListener((button, checked) -> WeChatPlusApp.setRemoteBoolean(this, key, checked));
        root.addView(sw);
    }

    private void showLogs() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(32, 32, 32, 32);

        TextView heading = new TextView(this);
        heading.setText("WeChatPlus 本地记录");
        heading.setTextSize(22);
        page.addView(heading);

        logsView = new TextView(this);
        logsView.setTextSize(14);
        String logs = getSharedPreferences("wechatplus_logs", MODE_PRIVATE).getString("entries", "暂无记录");
        logsView.setText(logs);
        page.addView(logsView);

        Button back = new Button(this);
        back.setText("返回设置");
        back.setOnClickListener(v -> showSettings());
        page.addView(back);

        scroll.addView(page);
        setContentView(scroll);
    }
}

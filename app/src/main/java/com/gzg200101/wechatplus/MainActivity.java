package com.gzg200101.wechatplus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final String PREFS = "wechatplus_settings";
    private SharedPreferences prefs;
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        showSettings();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, float size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(0xFF202124);
        return view;
    }

    private void beginPage(String heading, String description) {
        ScrollView scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(28));
        scroll.addView(page);

        TextView title = text(heading, 25);
        title.setTypeface(null, 1);
        page.addView(title);

        TextView note = text(description, 14);
        note.setTextColor(0xFF5F6368);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteParams.topMargin = dp(8);
        noteParams.bottomMargin = dp(18);
        page.addView(note, noteParams);
        setContentView(scroll);
    }

    private void addSection(String title, String description) {
        TextView heading = text(title, 18);
        heading.setTypeface(null, 1);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(18);
        params.bottomMargin = dp(4);
        page.addView(heading, params);
        if (description != null && !description.isEmpty()) {
            TextView subtitle = text(description, 12);
            subtitle.setTextColor(0xFF777777);
            page.addView(subtitle);
        }
    }

    private void addSwitch(String label, String key) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextSize(16);
        sw.setPadding(0, dp(12), 0, dp(12));
        boolean defaultValue = key.equals("module_enabled") || key.equals("local_record")
                || key.equals("recall_log") || key.equals("time_seconds")
                || key.equals("text_recall") || key.equals("image_recall")
                || key.equals("moments_recall");
        sw.setChecked(prefs.getBoolean(key, defaultValue));
        sw.setOnCheckedChangeListener((button, checked) ->
                WeChatPlusApp.setRemoteBoolean(this, key, checked));
        page.addView(sw);
    }

    private void addButton(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        page.addView(button);
    }

    private void showSettings() {
        beginPage("WeChatPlus", "独立功能设置 · 微信 8.0.80（3202）\n每项功能可单独开关。设置保存在本机，并在 LSPosed 服务连接后同步。");

        addSection("模块总开关", "关闭后暂停增强模块功能。");
        addSwitch("启用 WeChatPlus", "module_enabled");

        addSection("消息显示", "聊天气泡下方的精确时间显示。");
        addSwitch("显示消息精确时间", "exact_time");
        addSwitch("时间显示到秒", "time_seconds");

        addSection("消息防撤回", "保留当前版本已有的防撤回选项。");
        addSwitch("文字消息防撤回", "text_recall");
        addSwitch("图片消息防撤回", "image_recall");

        addSection("朋友圈", "朋友圈相关选项。");
        addSwitch("朋友圈防撤回", "moments_recall");
        addSwitch("朋友圈广告过滤（实验）", "moments_ads");

        addSection("本地记录", "记录保存在本机应用私有空间，不上传。");
        addSwitch("记录撤回消息", "recall_log");
        addSwitch("保存本地记录", "local_record");
        addButton("查看本地记录", this::showLogs);
        addButton("查看朋友圈诊断信息", this::showLogs);
        addButton("诊断通道自检", this::runDiagnosticSelfTest);
        addButton("清空本地记录", this::confirmClearLogs);

        addSection("快捷工具", "第一版先支持粘贴文本后复制或提取网址；微信聊天内长按快捷菜单会在后续版本单独接入。");
        addButton("打开文本快捷工具", this::showTextTools);

        TextView footer = text("开发版设置中心 · 新功能将在独立分支测试，不影响正式版 #71。", 12);
        footer.setTextColor(0xFF777777);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(22);
        page.addView(footer, footerParams);
    }

    private void runDiagnosticSelfTest() {
        try {
            Bundle extras = new Bundle();
            extras.putString("diagnostic",
                    "[诊断自检] WeChatPlus 应用内 Provider 写入成功；若能看到此条，表示本地记录通道正常。");
            Bundle result = getContentResolver().call(
                    Uri.parse("content://" + getPackageName() + ".records"),
                    "append_moments_diagnostic", null, extras);
            if (result != null && result.getBoolean("saved", false)) {
                Toast.makeText(this, "自检成功：本地写入通道正常", Toast.LENGTH_LONG).show();
            } else {
                String error = result == null ? "Provider 未返回结果"
                        : result.getString("error", "未知原因");
                Toast.makeText(this, "自检失败：" + error, Toast.LENGTH_LONG).show();
            }
        } catch (Throwable error) {
            Toast.makeText(this, "自检异常：" + error.getClass().getSimpleName()
                    + "：" + error.getMessage(), Toast.LENGTH_LONG).show();
        }
        showLogs();
    }

    private void showTextTools() {
        beginPage("文本快捷工具", "粘贴一段聊天文字，可快速复制全文或提取其中的网址。此工具不会自动读取微信聊天记录。");

        EditText input = new EditText(this);
        input.setMinLines(5);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        input.setTextSize(15);
        input.setHint("在这里粘贴消息文字或链接…");
        page.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(150)));

        TextView countInfo = text("字数：0    行数：0", 12);
        countInfo.setTextColor(0xFF777777);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        countParams.topMargin = dp(4);
        countParams.bottomMargin = dp(8);
        page.addView(countInfo, countParams);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                int characters = Character.codePointCount(s, 0, s.length());
                int lines = s.length() == 0 ? 0 : s.toString().split("\\n", -1).length;
                countInfo.setText("字数：" + characters + "    行数：" + lines);
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        addButton("粘贴剪贴板内容", () -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null && clipboard.hasPrimaryClip()
                    && clipboard.getPrimaryClip().getItemCount() > 0) {
                CharSequence value = clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);
                input.setText(value);
                input.setSelection(input.length());
            } else {
                Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
            }
        });

        addButton("复制全部文字", () -> {
            String value = input.getText().toString();
            if (value.trim().isEmpty()) {
                Toast.makeText(this, "请先输入或粘贴文字", Toast.LENGTH_SHORT).show();
                return;
            }
            copyToClipboard("WeChatPlus 文本", value);
        });

        final String[] previousText = {null};
        final ArrayList<String> extracted = new ArrayList<>();
        addButton("整理文本（清理空格和多余空行）", () -> {
            String value = input.getText().toString();
            if (value.trim().isEmpty()) {
                Toast.makeText(this, "请先输入或粘贴文字", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n");
            StringBuilder cleaned = new StringBuilder();
            boolean previousBlank = true;
            for (String line : lines) {
                String trimmed = line.trim();
                boolean blank = trimmed.isEmpty();
                if (blank) {
                    if (!previousBlank && cleaned.length() > 0) cleaned.append('\n');
                } else {
                    if (cleaned.length() > 0 && cleaned.charAt(cleaned.length() - 1) != '\n') {
                        cleaned.append('\n');
                    }
                    cleaned.append(trimmed);
                }
                previousBlank = blank;
            }
            previousText[0] = value;
            input.setText(cleaned.toString().trim());
            input.setSelection(input.length());
            Toast.makeText(this, "文本整理完成，可撤销", Toast.LENGTH_SHORT).show();
        });

        addButton("删除重复行（保留首次出现）", () -> {
            String value = input.getText().toString();
            if (value.trim().isEmpty()) {
                Toast.makeText(this, "请先输入或粘贴文字", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
            java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
            StringBuilder unique = new StringBuilder();
            int removed = 0;
            for (String line : lines) {
                if (seen.add(line)) {
                    if (unique.length() > 0) unique.append('\n');
                    unique.append(line);
                } else {
                    removed++;
                }
            }
            if (removed == 0) {
                Toast.makeText(this, "没有发现重复行", Toast.LENGTH_SHORT).show();
                return;
            }
            previousText[0] = value;
            input.setText(unique.toString());
            input.setSelection(input.length());
            Toast.makeText(this, "已删除 " + removed + " 行重复内容，可撤销", Toast.LENGTH_SHORT).show();
        });

        addButton("删除所有空白行", () -> {
            String value = input.getText().toString();
            if (value.trim().isEmpty()) {
                Toast.makeText(this, "请先输入或粘贴文字", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
            StringBuilder filtered = new StringBuilder();
            int removed = 0;
            boolean first = true;
            for (String line : lines) {
                if (line.trim().isEmpty()) {
                    removed++;
                    continue;
                }
                if (!first) filtered.append('\n');
                filtered.append(line);
                first = false;
            }
            if (removed == 0) {
                Toast.makeText(this, "没有发现空白行", Toast.LENGTH_SHORT).show();
                return;
            }
            previousText[0] = value;
            input.setText(filtered.toString());
            input.setSelection(input.length());
            Toast.makeText(this, "已删除 " + removed + " 行空白行，可撤销", Toast.LENGTH_SHORT).show();
        });

        addButton("撤销上次整理", () -> {
            if (previousText[0] == null) {
                Toast.makeText(this, "暂无可撤销的整理操作", Toast.LENGTH_SHORT).show();
                return;
            }
            input.setText(previousText[0]);
            input.setSelection(input.length());
            previousText[0] = null;
            Toast.makeText(this, "已恢复整理前的文本", Toast.LENGTH_SHORT).show();
        });

        addButton("清空文本", () -> new AlertDialog.Builder(this)
                .setTitle("清空文本")
                .setMessage("确定清空当前输入、撤销缓存和已提取的网址吗？")
                .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("清空", (dialog, which) -> {
                    input.setText("");
                    previousText[0] = null;
                    extracted.clear();
                    Toast.makeText(this, "文本已清空", Toast.LENGTH_SHORT).show();
                })
                .show());

        TextView resultTitle = text("提取的网址", 17);
        resultTitle.setTypeface(null, 1);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(18);
        page.addView(resultTitle, titleParams);

        TextView result = text("尚未提取", 14);
        result.setTextIsSelectable(true);
        result.setPadding(0, dp(8), 0, dp(8));
        page.addView(result);

        addButton("提取网址", () -> {
            extracted.clear();
            Matcher matcher = Pattern.compile("(?i)(https?://|www\\.)[^\\s<>\\\"']+").matcher(
                    input.getText().toString());
            while (matcher.find()) {
                String url = matcher.group();
                while (url.endsWith(".") || url.endsWith(",") || url.endsWith("!")
                        || url.endsWith("?") || url.endsWith(")") || url.endsWith("]")) {
                    url = url.substring(0, url.length() - 1);
                }
                if (!url.isEmpty() && !extracted.contains(url)) extracted.add(url);
            }
            if (extracted.isEmpty()) {
                result.setText("没有找到网址");
            } else {
                StringBuilder builder = new StringBuilder();
                for (String url : extracted) builder.append(url).append('\n');
                result.setText(builder.toString().trim());
            }
        });

        addButton("复制提取结果", () -> {
            if (extracted.isEmpty()) {
                Toast.makeText(this, "请先提取网址", Toast.LENGTH_SHORT).show();
                return;
            }
            StringBuilder builder = new StringBuilder();
            for (String url : extracted) builder.append(url).append('\n');
            copyToClipboard("WeChatPlus 链接", builder.toString().trim());
        });

        addButton("返回设置", this::showSettings);
    }

    private void copyToClipboard(String label, String value) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, "无法访问剪贴板", Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
        Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show();
    }

    private void showLogs() {
        beginPage("WeChatPlus 本地记录", "撤回记录与朋友圈诊断信息均保存在本机。朋友圈诊断只包含界面控件类名、资源ID及时间标签标记，不保存动态正文。支持关键词筛选、复制和分享导出。");

        EditText query = new EditText(this);
        query.setSingleLine(true);
        query.setTextSize(15);
        query.setHint("搜索会话、消息内容或消息类型…");
        page.addView(query, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));

        TextView logs = text("", 14);
        logs.setTextIsSelectable(true);
        logs.setPadding(0, dp(12), 0, dp(12));
        page.addView(logs);

        Runnable refresh = () -> {
            String all = getSharedPreferences("wechatplus_logs", MODE_PRIVATE)
                    .getString("entries", "");
            String keyword = query.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            if (all.isEmpty()) {
                logs.setText("暂无记录");
                return;
            }
            if (keyword.isEmpty()) {
                logs.setText(all);
                return;
            }
            String[] records = all.split("(?=\\[\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\] )");
            StringBuilder filtered = new StringBuilder();
            for (String record : records) {
                if (record.toLowerCase(java.util.Locale.ROOT).contains(keyword)) {
                    if (filtered.length() > 0) filtered.append("\n\n");
                    filtered.append(record.trim());
                }
            }
            logs.setText(filtered.length() == 0 ? "没有找到匹配的记录" : filtered.toString());
        };

        addButton("搜索记录", refresh);
        addButton("显示全部", () -> {
            query.setText("");
            refresh.run();
        });
        addButton("复制当前显示内容", () -> {
            String value = logs.getText().toString();
            if (value.trim().isEmpty() || "暂无记录".equals(value)
                    || "没有找到匹配的记录".equals(value)) {
                Toast.makeText(this, "没有可复制的记录", Toast.LENGTH_SHORT).show();
                return;
            }
            copyToClipboard("WeChatPlus 本地记录", value);
        });
        addButton("分享 / 导出全部记录", () -> {
            String all = getSharedPreferences("wechatplus_logs", MODE_PRIVATE)
                    .getString("entries", "");
            if (all.trim().isEmpty()) {
                Toast.makeText(this, "暂无可导出的记录", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, "WeChatPlus 本地撤回记录");
            share.putExtra(Intent.EXTRA_TEXT, all);
            startActivity(Intent.createChooser(share, "导出本地记录"));
        });
        addButton("清空全部记录", this::confirmClearLogs);
        addButton("返回设置", this::showSettings);
        refresh.run();
    }

    private void confirmClearLogs() {
        new AlertDialog.Builder(this)
                .setTitle("清空本地记录")
                .setMessage("确定删除本机保存的全部撤回记录吗？此操作无法恢复。")
                .setNegativeButton("取消", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("清空", (dialog, which) -> {
                    getSharedPreferences("wechatplus_logs", MODE_PRIVATE)
                            .edit().clear().apply();
                    Toast.makeText(this, "本地记录已清空", Toast.LENGTH_SHORT).show();
                    showLogs();
                })
                .show();
    }
}

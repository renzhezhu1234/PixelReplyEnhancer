package dev.local.wechatlite;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class StatusActivity extends Activity {
    private TextView compatibility;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        setTitle(R.string.app_name);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        int margin = Math.round(getResources().getDisplayMetrics().density * 22);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(margin, margin, margin, margin);
        scroll.addView(layout);
        setContentView(scroll);
        label(layout, "版本 " + BuildConfig.VERSION_NAME, 25);
        label(layout, "微信 · Google Play 8.0.80（3202、3204）", 19);
        compatibility = label(layout, "正在核对版本和安装包签名…", 16);
        label(layout, "收到消息防撤回", 19);
        label(layout, "仅对已落入本机会话、能核对服务器消息 ID 和收发方向的记录生效。", 16);
        label(layout, "通知栏手动回复", 19);
        label(layout, "支持的单聊通知会显示“回复”。在配对手表上打开新通知，输入文字并确认。账号改变、通知已失效或无法核验时会放弃投递。", 16);
        label(layout, "测试范围", 19);
        label(layout, "此页显示安装包匹配情况。模块加载情况请在 LSPosed 查看，功能效果需用测试账号验证。", 16);
        new Thread(() -> {
            String state;
            try { state = Target.inspect(this).message; }
            catch (PackageManager.NameNotFoundException e) { state = "当前用户空间未检测到目标应用"; }
            catch (Exception | LinkageError e) { state = "无法读取安装包并完成核验"; }
            String result = state;
            runOnUiThread(() -> { if (!isDestroyed()) compatibility.setText(result); });
        }, "PixelReply-status").start();
    }

    private TextView label(LinearLayout layout, String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setPadding(0, Math.round(getResources().getDisplayMetrics().density * 12), 0, 0);
        layout.addView(view);
        return view;
    }
}



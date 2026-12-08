package com.doubao.minibrowser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final int C_BAR = 0xFFF2F3F5;
    private static final int C_BAR2 = 0xFFE3E6EA;
    private static final int C_TEXT = 0xFF111827;

    private FrameLayout container;
    private EditText urlBar;
    private ProgressBar bar;
    private TextView tabLabel;
    private final List<WebView> webViews = new ArrayList<>();
    private int current = -1;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences("browser", MODE_PRIVATE);

        LinearLayout rootView = new LinearLayout(this);
        rootView.setOrientation(LinearLayout.VERTICAL);
        rootView.setBackgroundColor(0xFFFFFFFF);

        // ---- 第一行：后退 / 前进 / 地址栏 / GO ----
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        row1.setBackgroundColor(C_BAR);
        row1.setPadding(dp(4), dp(4), dp(4), dp(4));

        row1.addView(makeBtn("\u2190", dp(38), new View.OnClickListener() {
            public void onClick(View v) { if (cur() != null && cur().canGoBack()) cur().goBack(); }
        }));
        row1.addView(makeBtn("\u2192", dp(38), new View.OnClickListener() {
            public void onClick(View v) { if (cur() != null && cur().canGoForward()) cur().goForward(); }
        }));

        urlBar = new EditText(this);
        urlBar.setSingleLine(true);
        urlBar.setTextSize(14);
        urlBar.setTextColor(C_TEXT);
        urlBar.setHintTextColor(0xFF9CA3AF);
        urlBar.setHint("搜索或输入网址");
        urlBar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBar.setBackground(makeRound(0xFFFFFFFF, dp(16)));
        urlBar.setPadding(dp(10), dp(4), dp(10), dp(4));
        urlBar.setSelectAllOnFocus(true);
        urlBar.setImeOptions(EditorInfo.IME_ACTION_GO);

        // 双击地址栏 = 全选，方便直接输入
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                urlBar.selectAll();
                return true;
            }
        });
        urlBar.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                gd.onTouchEvent(e);
                return false;
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row1.addView(urlBar, lp);

        row1.addView(makeBtn("GO", dp(44), new View.OnClickListener() {
            public void onClick(View v) { open(urlBar.getText().toString()); }
        }));
        rootView.addView(row1);

        // ---- 第二行：收藏 / 书签 / 新标签 / 标签计数 ----
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setBackgroundColor(C_BAR2);
        row2.setPadding(dp(4), dp(2), dp(4), dp(2));

        row2.addView(makeBtn("\u2605 收藏", dp(64), new View.OnClickListener() {
            public void onClick(View v) { addBookmark(); }
        }));
        row2.addView(makeBtn("\u2261 书签", dp(64), new View.OnClickListener() {
            public void onClick(View v) { showBookmarks(); }
        }));
        row2.addView(makeBtn("\uff0b 标签", dp(64), new View.OnClickListener() {
            public void onClick(View v) { newTab("https://www.baidu.com"); }
        }));

        tabLabel = new TextView(this);
        tabLabel.setTextSize(12);
        tabLabel.setTextColor(C_TEXT);
        tabLabel.setGravity(Gravity.CENTER);
        tabLabel.setPadding(dp(6), dp(4), dp(6), dp(4));
        tabLabel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showTabs(); }
        });
        row2.addView(tabLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        rootView.addView(row2);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        rootView.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        container = new FrameLayout(this);
        rootView.addView(container, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(rootView);

        urlBar.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                open(urlBar.getText().toString());
                return true;
            }
        });

        String start = "https://www.baidu.com";
        Uri data = getIntent() == null ? null : getIntent().getData();
        if (data != null) start = data.toString();
        newTab(start);
    }

    // ---------- 标签页 ----------

    private WebView newWeb() {
        WebView web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (u != null && (u.startsWith("http://") || u.startsWith("https://"))) v.loadUrl(u);
                return true; // 其他 scheme 直接忽略
            }
            @Override
            public void onPageFinished(WebView v, String u) {
                if (v == cur()) urlBar.setText(u);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                if (v != cur()) return;
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
                bar.setProgress(p);
            }
        });
        return web;
    }

    private void newTab(String url) {
        WebView web = newWeb();
        webViews.add(web);
        container.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        switchTo(webViews.size() - 1);
        if (url != null) web.loadUrl(url);
    }

    private void switchTo(int i) {
        if (i < 0 || i >= webViews.size()) return;
        for (int k = 0; k < webViews.size(); k++) {
            webViews.get(k).setVisibility(k == i ? View.VISIBLE : View.GONE);
        }
        current = i;
        String u = webViews.get(i).getUrl();
        urlBar.setText(u == null ? "" : u);
        updateTabLabel();
    }

    private void closeTab(int i) {
        if (i < 0 || i >= webViews.size() || webViews.size() <= 1) return;
        WebView web = webViews.remove(i);
        container.removeView(web);
        web.destroy();
        switchTo(Math.max(0, Math.min(i, webViews.size() - 1)));
    }

    private WebView cur() {
        if (current < 0 || current >= webViews.size()) return null;
        return webViews.get(current);
    }

    private void updateTabLabel() {
        tabLabel.setText("标签 " + (current + 1) + "/" + webViews.size());
    }

    private void showTabs() {
        final List<String> items = new ArrayList<>();
        for (int i = 0; i < webViews.size(); i++) {
            WebView w = webViews.get(i);
            String t = w.getTitle();
            String u = w.getUrl();
            if (t == null || t.trim().isEmpty()) t = u == null ? "新标签页" : u;
            items.add((i == current ? "\u25cf " : "\u25cb ") + t);
        }
        new AlertDialog.Builder(this)
                .setTitle("标签页")
                .setItems(items.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { switchTo(which); }
                })
                .setNeutralButton("\uff0b 新标签", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { newTab("https://www.baidu.com"); }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------- 书签 ----------

    private List<String> loadBookmarks() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString("bookmarks", "");
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            if (line.trim().isEmpty()) continue;
            out.add(line);
        }
        return out;
    }

    private void addBookmark() {
        WebView w = cur();
        if (w == null) return;
        String u = w.getUrl();
        if (u == null || u.isEmpty()) return;
        String t = w.getTitle();
        if (t == null || t.trim().isEmpty()) t = u;
        List<String> list = loadBookmarks();
        for (String line : list) {
            if (line.endsWith("\u0001" + u)) {
                toastShort("已经在书签里了");
                return;
            }
        }
        list.add(t + "\u0001" + u);
        saveBookmarks(list);
        toastShort("已收藏：" + t);
    }

    private void saveBookmarks(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String line : list) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(line);
        }
        prefs.edit().putString("bookmarks", sb.toString()).apply();
    }

    private void showBookmarks() {
        final List<String> list = loadBookmarks();
        if (list.isEmpty()) {
            toastShort("还没有书签，点「★ 收藏」添加");
            return;
        }
        final String[] items = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            String[] parts = list.get(i).split("\u0001");
            String t = parts.length > 0 ? parts[0] : list.get(i);
            String u = parts.length > 1 ? parts[1] : "";
            items[i] = t + "\n" + u;
        }
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("书签（长按删除）")
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String[] parts = list.get(which).split("\u0001");
                        if (parts.length > 1) open(parts[1]);
                    }
                })
                .setNegativeButton("关闭", null)
                .create();
        dlg.show();
        // 长按删除
        android.widget.ListView lv = dlg.getListView();
        lv.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> parent, View view, final int pos, long id) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("删除这条书签？")
                        .setMessage(items[pos])
                        .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                list.remove(pos);
                                saveBookmarks(list);
                                toastShort("已删除");
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
                return true;
            }
        });
    }

    // ---------- 导航 ----------

    private void open(String raw) {
        String u = raw == null ? "" : raw.trim();
        if (u.isEmpty()) return;
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            if (u.contains(".") && !u.contains(" ")) u = "https://" + u;
            else u = "https://www.baidu.com/s?wd=" + Uri.encode(u);
        }
        WebView w = cur();
        if (w == null) { newTab(u); return; }
        w.loadUrl(u);
        urlBar.clearFocus();
    }

    @Override
    public void onBackPressed() {
        WebView w = cur();
        if (w != null && w.canGoBack()) { w.goBack(); return; }
        if (webViews.size() > 1) { closeTab(current); return; }
        super.onBackPressed();
    }

    // ---------- 小工具 ----------

    private Button makeBtn(String text, int widthPx, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(C_TEXT);
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setBackground(makeRound(0x00000000, 0));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(widthPx, dp(34));
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable makeRound(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        if (radius > 0) d.setCornerRadius(radius);
        return d;
    }

    private void toastShort(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}

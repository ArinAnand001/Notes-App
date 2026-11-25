package com.anand.notes;

import android.content.Context;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * PDF export: lays the note out in an off-screen page (with its images) and opens Android's
 * print screen, where "Save as PDF" creates the file.
 */
final class Printer {
    private static WebView current;      // kept alive until printing has started

    private Printer() {}

    static void print(MainActivity a, String title, String html) {
        WebView w = new WebView(a);
        w.getSettings().setJavaScriptEnabled(false);
        w.getSettings().setAllowFileAccess(false);
        w.getSettings().setAllowContentAccess(false);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return a.serve(request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                PrintManager pm = (PrintManager) a.getSystemService(Context.PRINT_SERVICE);
                if (pm == null) return;
                String name = title == null || title.trim().isEmpty() ? "Note" : title.trim();
                PrintDocumentAdapter adapter = view.createPrintDocumentAdapter(name);
                a.expectExternal();
                pm.print(name, adapter, new PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                        .build());
            }
        });
        current = w;
        w.loadDataWithBaseURL(Config.ORIGIN + "/", html, "text/html", "UTF-8", null);
    }
}

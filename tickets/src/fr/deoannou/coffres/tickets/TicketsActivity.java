package fr.deoannou.coffres.tickets;

import android.app.*;
import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.*;

public final class TicketsActivity extends Activity {
    private static final String ENTRY = "https://script.google.com/macros/s/AKfycbyACsMvk1luR3c7ClDbIA-8Q1GmiF1VnYP3hLs9WigTzJbb6rk-SPeZRtHK7xHStekJGg/exec?portail=tickets";
    private WebView web;
    private static boolean googleFrame(Uri uri) {
        String host = uri.getHost();
        return "https".equals(uri.getScheme()) && uri.getPort() == -1 && uri.getUserInfo() == null &&
            host != null && (host.equals("script.google.com") || host.equals("script.googleusercontent.com") || host.endsWith("-script.googleusercontent.com"));
    }
    private static boolean topAllowed(Uri u) {
        return ENTRY.equals(u.toString()) || (googleFrame(u) && "script.googleusercontent.com".equals(u.getHost()) && "/macros/echo".equals(u.getPath()));
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff11151b);
        getWindow().setNavigationBarColor(0xff11151b);
        web = new WebView(this);
        web.setBackgroundColor(Color.WHITE);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setUserAgentString(settings.getUserAgentString()+" KvgCoffres/1");
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r) {
                return !(r.isForMainFrame() ? topAllowed(r.getUrl()) : googleFrame(r.getUrl()) || "about:blank".equals(r.getUrl().toString()));
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r) {
                if(r.isForMainFrame() && !topAllowed(r.getUrl())) return new WebResourceResponse("text/plain","utf-8",new ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e) {
                if(r.isForMainFrame()) failure();
            }
            @Override public void onReceivedHttpError(WebView w,WebResourceRequest r,WebResourceResponse e) {
                if(r.isForMainFrame() && e.getStatusCode()>=400) failure();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsPrompt(WebView w,String url,String message,String value,JsPromptResult result) {
                if("KVG_TICKET_PDF".equals(message) && url!=null && googleFrame(Uri.parse(url)) && value!=null && value.length()<8500000) {
                    result.confirm(""); showPdf(value); return true;
                }
                result.cancel(); return true;
            }
        });
        setContentView(web); web.loadUrl(ENTRY);
    }
    private void failure() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(40,40,40,40);
        TextView info = new TextView(this); info.setText("Connexion à KVG Coffres indisponible."); box.addView(info);
        Button retry = new Button(this); retry.setText("Réessayer"); box.addView(retry);
        retry.setOnClickListener(v->{setContentView(web);web.loadUrl(ENTRY);}); setContentView(box);
    }
    private void showPdf(String raw) {
        File file=null; ParcelFileDescriptor fd=null; PdfRenderer renderer=null;
        try {
            byte[] bytes=Base64.decode(raw,Base64.DEFAULT);
            if(bytes.length<5 || bytes[0]!='%' || bytes[1]!='P' || bytes[2]!='D' || bytes[3]!='F' || bytes[4]!='-') throw new IOException();
            file=File.createTempFile("justificatif-",".pdf",getCacheDir());
            try(FileOutputStream out=new FileOutputStream(file)){out.write(bytes);}
            fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY); renderer=new PdfRenderer(fd);
            if(renderer.getPageCount()<1) throw new IOException();
            final PdfRenderer pdf=renderer; final ParcelFileDescriptor source=fd; final File temp=file;
            LinearLayout body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
            ImageView image=new ImageView(this); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            body.addView(image,new LinearLayout.LayoutParams(-1,0,1));
            LinearLayout bar=new LinearLayout(this); bar.setGravity(Gravity.CENTER); body.addView(bar);
            Button prev=new Button(this),next=new Button(this); TextView counter=new TextView(this);
            prev.setText("Précédent");next.setText("Suivant");bar.addView(prev);bar.addView(counter);bar.addView(next);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Justificatif du ticket").setView(body).setPositiveButton("Fermer",null).create();
            final int[] index={0}; final Bitmap[] bitmap={null};
            Runnable draw=()->{
                try(PdfRenderer.Page page=pdf.openPage(index[0])){
                    float scale=1800f/Math.max(1,Math.max(page.getWidth(),page.getHeight()));
                    Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(page.getWidth()*scale)),Math.max(1,Math.round(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE);page.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    image.setImageBitmap(b);if(bitmap[0]!=null)bitmap[0].recycle();bitmap[0]=b;
                    counter.setText((index[0]+1)+" / "+pdf.getPageCount());prev.setEnabled(index[0]>0);next.setEnabled(index[0]+1<pdf.getPageCount());
                } catch(RuntimeException e){Toast.makeText(this,"Page illisible.",Toast.LENGTH_LONG).show();}
            };
            prev.setOnClickListener(v->{index[0]--;draw.run();});next.setOnClickListener(v->{index[0]++;draw.run();});
            dialog.setOnDismissListener(d->{image.setImageDrawable(null);if(bitmap[0]!=null)bitmap[0].recycle();pdf.close();try{source.close();}catch(IOException ignored){}temp.delete();});
            dialog.show();dialog.getWindow().setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*.88));draw.run();
        } catch(Exception e){
            if(renderer!=null) renderer.close(); if(fd!=null)try{fd.close();}catch(IOException ignored){}
            if(file!=null)file.delete(); Toast.makeText(this,"Impossible de lire ce justificatif PDF.",Toast.LENGTH_LONG).show();
        }
    }
    @Override public void onBackPressed(){finish();}
}

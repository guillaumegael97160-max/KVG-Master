package com.laboratoirekvg.master;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class AndroidAlerts {
    static final String ENDPOINT = "https://script.google.com/macros/s/AKfycbyACsMvk1luR3c7ClDbIA-8Q1GmiF1VnYP3hLs9WigTzJbb6rk-SPeZRtHK7xHStekJGg/exec";
    static final String CHANNEL = "kvg_master_activite";
    static final String PAIR_PROMPT = "Code pour associer un téléphone KVG (valable 10 minutes)";
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final int JOB = 672041;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("android_notifications", Context.MODE_PRIVATE); }
    static boolean paired(Context c) { return prefs(c).contains("key"); }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Alertes KVG Master", NotificationManager.IMPORTANCE_HIGH));
    }
    static boolean enabled(Context c) {
        channel(c);
        NotificationManager m = c.getSystemService(NotificationManager.class);
        return m.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 26 ||
                m.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE);
    }
    static boolean schedule(Context c) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(JOB) != null) return true;
        JobInfo job = new JobInfo.Builder(JOB, new ComponentName(c, AlertSyncJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15 * 60_000L).setPersisted(true).build();
        return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS;
    }
    static boolean post(Context c, String text, boolean test) {
        if (!enabled(c)) return false;
        Intent intent = new Intent(c, MainActivity.class).setAction("KVG_OPEN_MASTER")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(c, 0, intent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_kvg_alert).setContentTitle(test ? "Test KVG Master" : "KVG Master")
                .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE);
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        try { c.getSystemService(NotificationManager.class).notify(test ? 501 : 502, b.build()); return true; }
        catch (SecurityException denied) { return false; }
    }

    private static JSONObject request(String action, String field, String value) throws Exception {
        byte[] body = new JSONObject().put("protocol","kvg-android-1").put("action",action).put(field,value)
                .toString().getBytes(StandardCharsets.UTF_8);
        URL url = new URL(ENDPOINT);
        for (int step=0; step<3; step++) {
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(12_000); conn.setReadTimeout(65_000);
                if (step==0) {
                    conn.setRequestMethod("POST"); conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
                    try (OutputStream out=conn.getOutputStream()) { out.write(body); }
                }
                int status=conn.getResponseCode();
                if (status==302 || status==303) {
                    URL next=new URL(url,conn.getHeaderField("Location"));
                    if (!"https".equals(next.getProtocol()) || !"script.googleusercontent.com".equals(next.getHost())
                            || next.getUserInfo()!=null || next.getPort()!=-1) throw new IOException("Redirection inattendue");
                    url=next; continue;
                }
                if (status!=200) throw new IOException("Service indisponible");
                try (InputStream in=conn.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                    byte[] buf=new byte[2048]; int n;
                    while ((n=in.read(buf))!=-1) { if (out.size()+n>16_384) throw new IOException("Réponse inattendue"); out.write(buf,0,n); }
                    return new JSONObject(out.toString("UTF-8"));
                }
            } finally { conn.disconnect(); }
        }
        throw new IOException("Service indisponible");
    }
    static String pair(Context c,String code) throws Exception {
        if (paired(c)) return "Ce téléphone est déjà associé.";
        JSONObject reply=request("pair","code",code);
        if (!reply.optBoolean("ok")) return "code".equals(reply.optString("reason")) ?
                "Code expiré ou incorrect. Génère un nouveau code dans la cloche du Master." : "Association indisponible. Réessaie.";
        String key=reply.getString("key");
        if (!key.matches("[a-f0-9]{64}")) throw new IOException();
        JSONObject initial=reply.getJSONObject("state");
        if (!prefs(c).edit().putString("key",key).putString("state",initial.toString())
                .putLong("last",System.currentTimeMillis()).commit()) throw new IOException();
        return schedule(c) ? "Téléphone associé aux alertes du Master." : "Téléphone associé. Rouvre l’application pour relancer le suivi.";
    }
    static void unlink(Context c) throws Exception {
        String key=prefs(c).getString("key","");
        JSONObject reply=request("unlink","key",key);
        if (!reply.optBoolean("ok") && !"device".equals(reply.optString("reason"))) throw new IOException();
        clear(c);
    }
    private static void clear(Context c) {
        prefs(c).edit().clear().commit();
        c.getSystemService(JobScheduler.class).cancel(JOB);
    }
    static boolean poll(Context c) throws Exception {
        if (!paired(c) || !enabled(c)) return true;
        String key=prefs(c).getString("key","");
        JSONObject reply=request("poll","key",key);
        if (!reply.optBoolean("ok")) {
            if ("device".equals(reply.optString("reason"))) { clear(c); return true; }
            throw new IOException();
        }
        JSONObject state=reply.getJSONObject("state");
        JSONObject previous=new JSONObject(prefs(c).getString("state","{}"));
        String[] fields={"alertes","mouvements","coffres","cloche"};
        String[] labels={"centre d’alertes","mouvements du laboratoire","concours pharmacies","cloche du Master"};
        List<String> changed=new ArrayList<>();
        for (int i=0;i<fields.length;i++) {
            String name=fields[i];
            if (!state.has(name)) continue;
            String value=state.getString(name);
            if (previous.has(name) && !value.equals(previous.getString(name))) changed.add(labels[i]);
            previous.put(name,value);
        }
        if (!changed.isEmpty() && !post(c,"Nouvelle activité · "+android.text.TextUtils.join(", ",changed),false)) return false;
        if (!prefs(c).edit().putString("state",previous.toString()).putLong("last",System.currentTimeMillis()).commit()) throw new IOException();
        return true;
    }
}

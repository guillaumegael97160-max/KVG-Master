package com.laboratoirekvg.master;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.EditText;
import android.widget.Toast;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Callable;

final class AlertSettings {
    private final MainActivity activity;
    private Runnable afterGrant;
    AlertSettings(MainActivity a) { activity=a; }
    void show() {
        boolean paired=AndroidAlerts.paired(activity);
        final String[] items=paired ? new String[]{"Tester sur Android","Vérifier maintenant","Réglages Android","Dissocier ce téléphone"}
                : new String[]{"Associer ce téléphone","Tester sur Android","Réglages Android"};
        new AlertDialog.Builder(activity).setTitle("Notifications KVG Master").setItems(items,(d,i)->{
            switch(items[i]){
                case "Tester sur Android": permit(()->{
                    boolean sent=AndroidAlerts.post(activity,"Les notifications KVG Master sont autorisées sur cet appareil.",true);
                    say(sent?"Test transmis à Android. Ouvre le volet de notifications.":"Android a bloqué le test.");
                });break;
                case "Associer ce téléphone": enterCode(); break;
                case "Réglages Android": settings();break;
                case "Vérifier maintenant":permit(()->work(()->{
                    AndroidAlerts.poll(activity);return AndroidAlerts.paired(activity)?"Vérification terminée.":"Association expirée.";
                }));break;
                default:new AlertDialog.Builder(activity).setMessage("Dissocier ce téléphone des alertes KVG Master ?")
                    .setPositiveButton("Dissocier",(dialog,w)->work(()->{AndroidAlerts.unlink(activity);return "Téléphone dissocié.";}))
                    .setNegativeButton("Garder",null).show();
            }
        }).setNeutralButton("État",(d,i)->new AlertDialog.Builder(activity).setTitle(paired?"Téléphone associé":"Téléphone à associer")
            .setMessage(statusText()).setPositiveButton("Fermer",null).show()).setNegativeButton("Fermer",null).show();
    }
    private String statusText() {
        long last=AndroidAlerts.prefs(activity).getLong("last",0);
        return (AndroidAlerts.enabled(activity)?"Notifications autorisées.":"Notifications désactivées.")
                +(last==0?"":"\nDernière vérification : "+DateFormat.getDateTimeInstance().format(new Date(last))+".")
                +"\nAndroid vérifie les nouvelles alertes en arrière-plan, environ toutes les 15 minutes. L’économie d’énergie peut retarder la vérification.";
    }
    void enterCode() {
        EditText code=new EditText(activity);code.setSingleLine(true);code.setHint("Code à 16 caractères");
        code.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        new AlertDialog.Builder(activity).setTitle("Associer ce téléphone").setMessage("Dans la cloche du Master, touche « Associer mon Android ». Si tu as déjà un code, colle-le ici.")
                .setView(code).setPositiveButton("Associer",(d,w)->pair(code.getText().toString())).setNegativeButton("Fermer",null).show();
    }
    void confirm(String code) {
        if(AndroidAlerts.paired(activity)){say("Ce téléphone est déjà associé.");return;}
        new AlertDialog.Builder(activity).setTitle("Recevoir les alertes sur cet Android ?")
            .setMessage("Les nouvelles alertes du Master apparaîtront dans le volet de notifications, y compris après avoir quitté l’application.")
            .setPositiveButton("Associer",(d,w)->pair(code)).setNegativeButton("Annuler",null).show();
    }
    private void pair(String raw) {
        String code=raw.trim().toUpperCase(Locale.ROOT);
        if(!code.matches("[A-F0-9]{16}")){say("Le code doit comporter 16 caractères.");return;}
        permit(()->work(()->AndroidAlerts.pair(activity.getApplicationContext(),code)));
    }
    private void permit(Runnable action) {
        if(AndroidAlerts.enabled(activity)){action.run();return;}
        if(Build.VERSION.SDK_INT>=33 && activity.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0){
            afterGrant=action;activity.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},812);return;
        }
        settings();
    }
    void granted() {
        Runnable action=afterGrant;afterGrant=null;
        if(AndroidAlerts.enabled(activity)){if(action!=null)action.run();}
        else new AlertDialog.Builder(activity).setMessage("Pour recevoir les alertes, autorise les notifications de KVG Master dans Android.")
                .setPositiveButton("Réglages",(d,w)->settings()).setNegativeButton("Fermer",null).show();
    }
    private void settings() {
        Intent intent;
        if(Build.VERSION.SDK_INT>=26){
            intent=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,activity.getPackageName());
        } else intent=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+activity.getPackageName()));
        activity.startActivity(intent);
    }
    private void work(Callable<String> task) {
        say("Connexion au Master…");
        AndroidAlerts.IO.execute(()->{
            String message;
            try{message=task.call();}catch(Exception failure){message="Le Master n’a pas confirmé la connexion. Vérifie Internet puis réessaie.";}
            final String result=message;
            activity.runOnUiThread(()->{if(!activity.isFinishing()&&!activity.isDestroyed())
                new AlertDialog.Builder(activity).setMessage(result).setPositiveButton("Fermer",null).show();});
        });
    }
    private void say(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
}

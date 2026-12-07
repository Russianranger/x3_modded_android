package io.github.russianranger.x3;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.regex.Pattern;

/**
 * For exported logs (0.1.15): the device's power and performance settings, to tell a power-mode
 * cap from heat. The Thor's fastest core stayed at 2477 of 3187 MHz through two runs; AYN keeps its
 * Standard / Performance / High Performance choice in a system setting whose name is not public,
 * so this lists the system and global settings whose names mention performance, power, fans or
 * heat, and Android's thermal status. Names that could identify the person or device are skipped.
 */
final class DeviceSettings {
    private static final Pattern WANTED=Pattern.compile("(?i).*(perf|power_mode|fan|thermal|boost|game_mode|cpu|gpu|ayn|sustain).*");
    private static final Pattern PRIVATE=Pattern.compile("(?i).*(name|account|mail|wifi|bluetooth|ssid|password|token|id$|android_id|serial|location|phone).*");
    private DeviceSettings(){}

    static JSONObject snapshot(Context context){
        JSONObject out=new JSONObject();
        try{
            out.put("system",matching(context,Settings.System.CONTENT_URI));
            out.put("global",matching(context,Settings.Global.CONTENT_URI));
            PowerManager power=(PowerManager)context.getSystemService(Context.POWER_SERVICE);
            if(power!=null){
                out.put("thermal_status",power.getCurrentThermalStatus());   // 0 none ... 6 shutdown
                out.put("power_save_mode",power.isPowerSaveMode());
                out.put("sustained_performance_supported",power.isSustainedPerformanceModeSupported());
                if(android.os.Build.VERSION.SDK_INT>=30){float headroom=power.getThermalHeadroom(10);if(!Float.isNaN(headroom))out.put("thermal_headroom_10s",(double)headroom);}
            }
        }catch(JSONException|RuntimeException e){try{out.put("error",String.valueOf(e));}catch(JSONException ignored){}}
        return out;
    }

    private static JSONObject matching(Context context,Uri table) throws JSONException {
        JSONObject found=new JSONObject();
        try(Cursor rows=context.getContentResolver().query(table,new String[]{"name","value"},null,null,null)){
            if(rows==null)return found;
            while(rows.moveToNext()&&found.length()<64){
                String name=rows.getString(0),value=rows.getString(1);
                if(name==null||!WANTED.matcher(name).matches()||PRIVATE.matcher(name).matches())continue;
                found.put(name,value==null?JSONObject.NULL:value.length()>64?value.substring(0,64):value);
            }
        }catch(RuntimeException e){found.put("error",e.getClass().getSimpleName());}
        return found;
    }
}

package io.github.russianranger.x3;

import android.content.Context;
import android.os.Build;
import android.os.PerformanceHintManager;

/**
 * Android's performance hints (ADPF) for X3's main thread (0.1.15, experiment). The 0.1.14 run
 * held 60 fps only some of the time, with X3's main thread busy 78 % and its core averaging
 * 2267 MHz below a 2477 MHz cap: there was room to clock it higher. A hint session tells Android
 * the thread's frame budget (one frame at the display rate) and, once a second, how long frames
 * actually took; a frame over budget asks for a higher clock. Android accepts threads of other
 * processes with the app's user id; if it refuses, or the device has no hint service, the state
 * says why and nothing else changes.
 *
 * Opt-in since 0.1.16 (Options > Power and clocks): it never lifts a ceiling the player set (a
 * power mode or a governor tool such as ClusterTune), but within it a hint makes Android clock
 * the thread up sooner and longer, which costs power and heat on a device kept deliberately cool.
 */
final class PerformanceBoost {
    private PerformanceHintManager.Session session;
    private int tid;
    private long target;
    String state="waiting for X3's main thread";

    void update(Context context,int mainTid,double framesPerSecond,int displayRate){
        if(mainTid<=0)return;
        if(session==null||tid!=mainTid){
            close();tid=mainTid;target=1_000_000_000L/Math.max(1,displayRate);
            PerformanceHintManager manager=context.getSystemService(PerformanceHintManager.class);
            if(manager==null){state="no performance hint service";return;}
            try{session=manager.createHintSession(new int[]{mainTid},target);}
            catch(RuntimeException e){state="refused: "+e.getClass().getSimpleName();return;}
            state=session==null?"not supported on this device":"on, thread "+mainTid;
        }
        if(session==null||framesPerSecond<=1)return;
        try{session.reportActualWorkDuration(Math.round(1e9/framesPerSecond));}
        catch(RuntimeException e){state="report refused: "+e.getClass().getSimpleName();close();}
    }

    void close(){if(session!=null){try{session.close();}catch(RuntimeException ignored){}session=null;}tid=0;}

    static boolean available(){return Build.VERSION.SDK_INT>=31;}
}

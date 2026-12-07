package io.github.russianranger.x3;

import android.app.*;
import android.content.*;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Puts the companion panel on a second display (0.1.15, groundwork for the AYN Thor). The Thor's
 * lower 3.92-inch screen shows up to Android as a second display. A Presentation is used when
 * that display allows one (public presentation displays); otherwise CompanionActivity is started
 * on it. Either way the panel never takes key focus: the gamepad keeps driving the game, and any
 * key that lands on the panel anyway is handed back to the game.
 */
final class SecondScreen {
    private static volatile CompanionPanel.Host host;
    private static volatile KeyForwarder forwarder;
    /** Gamepad input that reached the panel's window anyway goes back to the game. */
    interface KeyForwarder {boolean forward(KeyEvent event);boolean forward(MotionEvent event);}
    static boolean gamepad(MotionEvent event){return (event.getSource()&(InputDevice.SOURCE_JOYSTICK|InputDevice.SOURCE_GAMEPAD))!=0;}

    private final Activity owner;
    private Presentation presentation;
    private boolean activityShown;
    String state="off";

    SecondScreen(Activity owner,CompanionPanel.Host panelHost,KeyForwarder keys){this.owner=owner;host=panelHost;forwarder=keys;}

    static Display find(Context context){
        DisplayManager manager=(DisplayManager)context.getSystemService(Context.DISPLAY_SERVICE);
        if(manager==null)return null;
        for(Display display:manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION))
            if(display.getDisplayId()!=Display.DEFAULT_DISPLAY&&display.isValid())return display;
        for(Display display:manager.getDisplays())
            if(display.getDisplayId()!=Display.DEFAULT_DISPLAY&&display.isValid()&&(display.getFlags()&Display.FLAG_PRIVATE)==0)return display;
        return null;
    }

    static boolean presentationAllowed(Display display){
        return (display.getFlags()&(Display.FLAG_PRESENTATION|Display.FLAG_PRIVATE))==Display.FLAG_PRESENTATION;
    }

    /** For exported logs: what the device reports, so the next build can pick the right screen. */
    static JSONArray describeDisplays(Context context){
        JSONArray out=new JSONArray();
        DisplayManager manager=(DisplayManager)context.getSystemService(Context.DISPLAY_SERVICE);
        if(manager==null)return out;
        for(Display display:manager.getDisplays()){
            try{
                android.graphics.Point size=new android.graphics.Point();display.getRealSize(size);
                out.put(new JSONObject().put("id",display.getDisplayId()).put("name",display.getName()).put("width",size.x).put("height",size.y)
                    .put("refresh_hz",(double)display.getRefreshRate()).put("flags",display.getFlags()).put("state",display.getState())
                    .put("presentation",presentationAllowed(display)));
            }catch(JSONException ignored){}
        }
        return out;
    }

    void show(){
        if(presentation!=null||activityShown)return;
        Display display=find(owner);
        if(display==null){state="no second display";return;}
        try{
            if(presentationAllowed(display)){
                presentation=new Presentation(owner,display){
                    @Override protected void onCreate(Bundle saved){
                        super.onCreate(saved);
                        // Touch only: the gamepad and keyboard stay with the game on the top screen.
                        if(getWindow()!=null)getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        setContentView(new CompanionPanel(getContext(),host));
                    }
                    @Override public boolean dispatchKeyEvent(KeyEvent event){KeyForwarder f=forwarder;return f!=null&&f.forward(event)||super.dispatchKeyEvent(event);}
                    @Override public boolean dispatchGenericMotionEvent(MotionEvent event){KeyForwarder f=forwarder;return gamepad(event)&&f!=null&&f.forward(event)||super.dispatchGenericMotionEvent(event);}
                };
                presentation.show();state="presentation on display "+display.getDisplayId();
            } else {
                ActivityOptions options=ActivityOptions.makeBasic().setLaunchDisplayId(display.getDisplayId());
                owner.startActivity(new Intent(owner,CompanionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK),options.toBundle());
                activityShown=true;state="activity on display "+display.getDisplayId();
            }
        }catch(RuntimeException e){presentation=null;activityShown=false;state="failed: "+e.getMessage();}
    }

    void hide(){
        if(presentation!=null){try{presentation.dismiss();}catch(RuntimeException ignored){}presentation=null;}
        if(activityShown){CompanionActivity.closeAll();activityShown=false;}
        state="off";
    }

    boolean showing(){return presentation!=null||activityShown;}

    static void forget(){host=null;forwarder=null;}

    /** Fallback host for displays that do not take a Presentation. */
    public static final class CompanionActivity extends Activity {
        private static final java.util.Set<CompanionActivity> open=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
        static void closeAll(){for(CompanionActivity a:new java.util.ArrayList<>(open))a.finish();}
        @Override protected void onCreate(Bundle saved){
            super.onCreate(saved);open.add(this);
            CompanionPanel.Host current=host;
            if(current==null){finish();return;}
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setContentView(new CompanionPanel(this,current));
        }
        @Override protected void onDestroy(){open.remove(this);super.onDestroy();}
        @Override public boolean dispatchKeyEvent(KeyEvent event){KeyForwarder f=forwarder;return f!=null&&f.forward(event)||super.dispatchKeyEvent(event);}
        @Override public boolean dispatchGenericMotionEvent(MotionEvent event){KeyForwarder f=forwarder;return gamepad(event)&&f!=null&&f.forward(event)||super.dispatchGenericMotionEvent(event);}
    }
}

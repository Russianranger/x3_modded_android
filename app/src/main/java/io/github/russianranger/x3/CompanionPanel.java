package io.github.russianranger.x3;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;

/**
 * The second-screen companion panel (0.1.15, groundwork): live stats, pages of X3 hotkeys built
 * from controls/second-screen.json and the keymap, a touchpad for X3's mouse-driven menus, and a
 * Map page that holds the map keys until a map view exists. It only draws and reports touches:
 * the Host (GameActivity) sends keys and pointer moves to the game.
 */
final class CompanionPanel extends LinearLayout {
    interface Host {
        void panelKeys(String combo,boolean down);
        void panelMove(float dx,float dy);
        void panelMouse(int button,boolean down);
        void panelWheel(int amount);
        String panelStats();
    }
    private static final int TEXT=0xffe6edf3,MUTED=0xff8b98a8,KEY=0xff1d2b3b,ACCENT=0xff4cc2ff;
    private final Host host;
    private final JSONObject actions;
    private final JSONArray pages;
    private final TextView stats;
    private final LinearLayout tabs;
    private final FrameLayout body;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private int page;
    private final Runnable tick=new Runnable(){@Override public void run(){stats.setText(host.panelStats());handler.postDelayed(this,1000);}};

    CompanionPanel(Context context,Host host){
        super(context);this.host=host;
        setOrientation(VERTICAL);setBackgroundColor(0xff05080c);setPadding(dp(10),dp(8),dp(10),dp(8));
        actions=asset(context,"controls/x3ap-keymap.json").optJSONObject("actions");
        JSONArray found=asset(context,"controls/second-screen.json").optJSONArray("pages");
        pages=found==null?new JSONArray():found;
        stats=new TextView(context);stats.setTextColor(0xffbfe8ff);stats.setTextSize(13);stats.setTypeface(Typeface.MONOSPACE);stats.setPadding(dp(4),0,dp(4),dp(6));
        addView(stats);
        HorizontalScrollView strip=new HorizontalScrollView(context);strip.setHorizontalScrollBarEnabled(false);
        tabs=new LinearLayout(context);tabs.setOrientation(HORIZONTAL);strip.addView(tabs);addView(strip);
        body=new FrameLayout(context);addView(body,new LayoutParams(-1,0,1));
        for(int i=0;i<pages.length();i++){
            final int index=i;
            Button tab=new Button(context);tab.setText(pages.optJSONObject(i).optString("name"));tab.setAllCaps(false);tab.setTextSize(14);
            tab.setOnClickListener(v->show(index));LayoutParams p=new LayoutParams(-2,dp(44));p.rightMargin=dp(6);tabs.addView(tab,p);
        }
        if(pages.length()==0){TextView none=new TextView(context);none.setText("Panel data missing from this build.");none.setTextColor(MUTED);body.addView(none);}
        else show(0);
    }

    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();handler.post(tick);}
    @Override protected void onDetachedFromWindow(){handler.removeCallbacks(tick);super.onDetachedFromWindow();}

    private void show(int index){
        page=index;body.removeAllViews();
        for(int i=0;i<tabs.getChildCount();i++){
            Button tab=(Button)tabs.getChildAt(i);boolean on=i==index;
            tab.setTextColor(on?0xff04121c:TEXT);tab.setBackground(rounded(on?ACCENT:KEY));
        }
        JSONObject spec=pages.optJSONObject(index);
        String kind=spec.optString("kind","keys");
        if(kind.equals("touchpad")){body.addView(touchpad());return;}
        LinearLayout column=new LinearLayout(getContext());column.setOrientation(VERTICAL);
        if(kind.equals("map")){
            TextView note=new TextView(getContext());note.setTextColor(MUTED);note.setTextSize(12);note.setPadding(dp(4),dp(4),dp(4),dp(6));
            note.setText("Map view: planned for this screen. For now these keys open and zoom X3's maps on the top screen.");
            column.addView(note);
        }
        column.addView(grid(spec.optJSONArray("actions")),new LayoutParams(-1,0,1));
        body.addView(column,new FrameLayout.LayoutParams(-1,-1));
    }

    /** Three columns of hold-able keys: pressed while touched, so Boost and the like work too. */
    private View grid(JSONArray ids){
        GridLayout grid=new GridLayout(getContext());grid.setColumnCount(3);grid.setUseDefaultMargins(false);
        if(ids==null)return grid;
        for(int i=0;i<ids.length();i++){
            JSONObject action=actions==null?null:actions.optJSONObject(ids.optString(i));
            if(action==null)continue;
            String combo=action.optString("key");
            Button key=new Button(getContext());key.setAllCaps(false);key.setTextColor(TEXT);key.setTextSize(15);
            key.setText(action.optString("short")+"\n"+keyLabel(combo));key.setBackground(rounded(KEY));
            key.setOnTouchListener((v,event)->{
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:v.setPressed(true);host.panelKeys(combo,true);v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);return true;
                    case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:v.setPressed(false);host.panelKeys(combo,false);return true;
                    default:return true;
                }
            });
            GridLayout.LayoutParams p=new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED,1f),GridLayout.spec(GridLayout.UNDEFINED,1f));
            p.width=0;p.height=dp(76);p.setMargins(dp(4),dp(4),dp(4),dp(4));grid.addView(key,p);
        }
        ScrollView scroll=new ScrollView(getContext());scroll.addView(grid);return scroll;
    }

    /** Drag to move X3's pointer, tap to click, two-finger tap for the right button. */
    private View touchpad(){
        LinearLayout column=new LinearLayout(getContext());column.setOrientation(VERTICAL);
        View pad=new View(getContext()){
            private float lastX,lastY,travel;private long downAt;private int fingers;
            private final Paint hint=new Paint(Paint.ANTI_ALIAS_FLAG);
            {setBackground(rounded(0xff0d1620));hint.setColor(MUTED);hint.setTextSize(dp(14));hint.setTextAlign(Paint.Align.CENTER);}
            @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.drawText("Touchpad · drag to move, tap to click, two fingers for right click",getWidth()/2f,getHeight()/2f,hint);}
            @Override public boolean onTouchEvent(MotionEvent event){
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:lastX=event.getX();lastY=event.getY();travel=0;downAt=event.getEventTime();fingers=1;return true;
                    case MotionEvent.ACTION_POINTER_DOWN:fingers=Math.max(fingers,event.getPointerCount());return true;
                    case MotionEvent.ACTION_MOVE:{
                        if(event.getPointerCount()>1)return true;
                        float dx=event.getX()-lastX,dy=event.getY()-lastY;lastX=event.getX();lastY=event.getY();travel+=Math.abs(dx)+Math.abs(dy);
                        host.panelMove(dx*1.6f,dy*1.6f);return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if(travel<dp(12)&&event.getEventTime()-downAt<300){int button=fingers>1?4:1;host.panelMouse(button,true);host.panelMouse(button,false);}
                        return true;
                    default:return true;
                }
            }
        };
        column.addView(pad,new LayoutParams(-1,0,1));
        LinearLayout row=new LinearLayout(getContext());row.setOrientation(HORIZONTAL);
        holdButton(row,"Left button",()->host.panelMouse(1,true),()->host.panelMouse(1,false));
        holdButton(row,"Right button",()->host.panelMouse(4,true),()->host.panelMouse(4,false));
        holdButton(row,"Scroll up",()->host.panelWheel(1),null);
        holdButton(row,"Scroll down",()->host.panelWheel(-1),null);
        column.addView(row);
        return column;
    }
    private void holdButton(LinearLayout row,String title,Runnable down,Runnable up){
        Button b=new Button(getContext());b.setText(title);b.setAllCaps(false);b.setTextColor(TEXT);b.setBackground(rounded(KEY));
        b.setOnTouchListener((v,event)->{
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN){v.setPressed(true);down.run();}
            else if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL){v.setPressed(false);if(up!=null)up.run();}
            return true;
        });
        LayoutParams p=new LayoutParams(0,dp(64),1);p.setMargins(dp(4),dp(6),dp(4),0);row.addView(b,p);
    }

    static String keyLabel(String combo){
        return combo.replace("ShiftLeft+","Shift+").replace("ControlLeft","Ctrl").replace("AltLeft+","Alt+").replace("Key","").replace("Digit","")
            .replace("Period",".").replace("Comma",",").replace("Numpad","Num ").replace("Arrow","");
    }
    private GradientDrawable shape(int color){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(12));return g;}
    private Drawable rounded(int color){return new RippleDrawable(ColorStateList.valueOf(0x55ffffff),shape(color),null);}
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private static JSONObject asset(Context context,String name){
        try(InputStream in=context.getAssets().open(name)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;while((n=in.read(b))>0&&out.size()<1<<20)out.write(b,0,n);
            return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }catch(Exception e){return new JSONObject();}
    }
}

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
 * The second-screen companion panel: live stats, pages of X3 hotkeys built from
 * controls/second-screen.json and the keymap, a touchpad for X3's mouse-driven menus, and a Map
 * page. It only draws and reports touches: the Host (GameActivity) sends keys and pointer moves
 * to the game.
 *
 * 0.1.18: drawn as a ship console (ConsoleStyle). Each key is a console button in its group's
 * colour with its name, what it does, its group and the X3 key it sends; its light comes on
 * while it is held. 0.1.19: an animated circuit board behind the keys, and a STATS key on the
 * tab row that shows or hides the status readout (both also in Options > Second screen).
 * 0.1.20: the Map page draws the universe from the game files (UniverseMapView), with the map
 * keys in a strip below it.
 */
final class CompanionPanel extends LinearLayout {
    interface Host {
        void panelKeys(String combo,boolean down);
        void panelMove(float dx,float dy);
        void panelMouse(int button,boolean down);
        void panelWheel(int amount);
        String panelStats();
    }
    private static final int TEXT=ConsoleStyle.TEXT,MUTED=ConsoleStyle.MUTED,CYAN=ConsoleStyle.CYAN,AMBER=ConsoleStyle.AMBER;
    private final Host host;
    private final JSONObject actions;
    private final JSONArray pages;
    private final TextView stats;
    private final LinearLayout tabs;
    private final FrameLayout body;
    private final View status;
    private final ConsoleStyle.Backdrop backdrop;
    private final android.content.SharedPreferences prefs;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private int page;
    private UniverseMapView universe;
    private final Runnable tick=new Runnable(){@Override public void run(){stats.setText(host.panelStats());handler.postDelayed(this,1000);}};

    CompanionPanel(Context context,Host host){
        super(context);this.host=host;
        prefs=context.getSharedPreferences("launch",Context.MODE_PRIVATE);
        backdrop=new ConsoleStyle.Backdrop(context,prefs.getBoolean("panel_animation",true));
        setOrientation(VERTICAL);setBackground(backdrop);setPadding(dp(8),dp(6),dp(8),dp(6));
        actions=asset(context,"controls/x3ap-keymap.json").optJSONObject("actions");
        JSONArray found=asset(context,"controls/second-screen.json").optJSONArray("pages");
        pages=found==null?new JSONArray():found;

        LinearLayout readout=new LinearLayout(context);readout.setOrientation(VERTICAL);
        readout.setBackground(new ConsoleStyle.Plate(context,CYAN,10,true,false));readout.setPadding(dp(14),dp(7),dp(26),dp(8));
        readout.addView(caption("SHIP STATUS",CYAN));
        stats=new TextView(context);stats.setTextColor(0xffbfe8ff);stats.setTextSize(12);stats.setTypeface(Typeface.MONOSPACE);stats.setLineSpacing(0,1.05f);
        readout.addView(stats);
        status=readout;status.setVisibility(prefs.getBoolean("panel_stats",true)?VISIBLE:GONE);
        addView(status,new LayoutParams(-1,-2));

        // the page tabs scroll; the STATS key stays at the right end of the row
        LinearLayout row=new LinearLayout(context);row.setOrientation(HORIZONTAL);row.setPadding(0,dp(4),0,dp(2));
        HorizontalScrollView strip=new HorizontalScrollView(context);strip.setHorizontalScrollBarEnabled(false);
        tabs=new LinearLayout(context);tabs.setOrientation(HORIZONTAL);strip.addView(tabs);
        row.addView(strip,new LayoutParams(0,dp(42),1));addView(row);
        body=new FrameLayout(context);addView(body,new LayoutParams(-1,0,1));
        for(int i=0;i<pages.length();i++){
            final int index=i;
            TextView tab=new TextView(context);tab.setText(pages.optJSONObject(i).optString("name").toUpperCase(java.util.Locale.ROOT));
            tab.setTextSize(13);tab.setTypeface(Typeface.DEFAULT_BOLD);tab.setLetterSpacing(0.08f);tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(16),0,dp(16),0);tab.setClickable(true);
            tab.setBackground(new ConsoleStyle.Plate(context,pageAccent(i),8,false,false));
            tab.setOnClickListener(v->{v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);show(index);});
            LayoutParams p=new LayoutParams(-2,dp(42));p.rightMargin=dp(2);tabs.addView(tab,p);
        }
        // STATS: show or hide the status readout; remembered for the next launch
        TextView toggle=new TextView(context);toggle.setText("STATS");toggle.setTextSize(13);toggle.setTypeface(Typeface.DEFAULT_BOLD);
        toggle.setLetterSpacing(0.08f);toggle.setGravity(Gravity.CENTER);toggle.setPadding(dp(16),0,dp(16),0);toggle.setClickable(true);
        ConsoleStyle.Plate toggleBackground=new ConsoleStyle.Plate(context,AMBER,8,true,false);toggle.setBackground(toggleBackground);
        toggleBackground.setLit(status.getVisibility()==VISIBLE);toggle.setTextColor(status.getVisibility()==VISIBLE?TEXT:MUTED);
        toggle.setOnClickListener(v->{
            boolean show=status.getVisibility()!=VISIBLE;
            status.setVisibility(show?VISIBLE:GONE);toggleBackground.setLit(show);toggle.setTextColor(show?TEXT:MUTED);
            prefs.edit().putBoolean("panel_stats",show).apply();v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        });
        LayoutParams tp=new LayoutParams(-2,dp(42));tp.leftMargin=dp(6);row.addView(toggle,tp);
        if(pages.length()==0){TextView none=new TextView(context);none.setText("Panel data missing from this build.");none.setTextColor(MUTED);body.addView(none);}
        else show(0);
    }

    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();handler.post(tick);backdrop.start();}
    @Override protected void onDetachedFromWindow(){handler.removeCallbacks(tick);backdrop.stop();super.onDetachedFromWindow();}
    @Override protected void onVisibilityChanged(View changed,int visibility){
        super.onVisibilityChanged(changed,visibility);
        if(backdrop==null)return;
        if(visibility==VISIBLE&&isAttachedToWindow())backdrop.start();else backdrop.stop();
    }

    /** A page's colour: its first key's group, so the Fleet tab is green and so on. */
    private int pageAccent(int index){
        JSONObject spec=pages.optJSONObject(index);
        JSONArray ids=spec==null?null:spec.optJSONArray("actions");
        if("touchpad".equals(spec==null?null:spec.optString("kind")))return CYAN;
        JSONObject first=ids==null||actions==null?null:actions.optJSONObject(ids.optString(0));
        return ConsoleStyle.accent(first==null?null:first.optString("group"));
    }

    private void show(int index){
        page=index;body.removeAllViews();
        for(int i=0;i<tabs.getChildCount();i++){
            TextView tab=(TextView)tabs.getChildAt(i);boolean on=i==index;
            ((ConsoleStyle.Plate)tab.getBackground()).setLit(on);
            tab.setTextColor(on?TEXT:MUTED);
        }
        JSONObject spec=pages.optJSONObject(index);
        String kind=spec.optString("kind","keys");
        if(kind.equals("touchpad")){body.addView(touchpad());return;}
        LinearLayout column=new LinearLayout(getContext());column.setOrientation(VERTICAL);
        if(kind.equals("map")){
            // kept between visits, so the zoom and the chosen sector stay
            if(universe==null)universe=new UniverseMapView(getContext(),new File(new AppPaths(getContext()).logs,"cache/x3-universe.json"));
            if(universe.getParent()!=null)((ViewGroup)universe.getParent()).removeView(universe);
            LayoutParams mp=new LayoutParams(-1,0,1);mp.setMargins(dp(4),dp(4),dp(4),dp(2));
            column.addView(universe,mp);
            column.addView(strip(spec.optJSONArray("actions")),new LayoutParams(-1,dp(64)));
        }else column.addView(grid(spec.optJSONArray("actions")),new LayoutParams(-1,0,1));
        body.addView(column,new FrameLayout.LayoutParams(-1,-1));
    }

    private TextView caption(String text,int color){
        TextView t=new TextView(getContext());t.setText(text);t.setTextColor(color);t.setTextSize(10);t.setTypeface(Typeface.DEFAULT_BOLD);t.setLetterSpacing(0.15f);
        return t;
    }

    /**
     * Three columns of console keys, pressed while touched so Boost and the like work too. Each
     * shows the key's name, what it does (the keymap's label, or its group when the label says
     * no more), the group, and the X3 key it sends.
     */
    private View grid(JSONArray ids){
        GridLayout grid=new GridLayout(getContext());grid.setColumnCount(3);grid.setUseDefaultMargins(false);
        if(ids==null)return grid;
        for(int i=0;i<ids.length();i++){
            JSONObject action=actions==null?null:actions.optJSONObject(ids.optString(i));
            if(action==null)continue;
            String combo=action.optString("key"),group=action.optString("group"),name=action.optString("short"),label=action.optString("label",name);
            int accent=ConsoleStyle.accent(group);
            LinearLayout key=new LinearLayout(getContext());key.setOrientation(VERTICAL);key.setClickable(true);
            key.setBackground(new ConsoleStyle.Plate(getContext(),accent,11,true,false));key.setPadding(dp(13),dp(8),dp(12),dp(7));
            key.setContentDescription(name+", "+label+", key "+keyLabel(combo));

            TextView title=new TextView(getContext());title.setText(name);title.setTextSize(15);title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_pressed},{}},new int[]{ConsoleStyle.mix(accent,0xffffffff,0.55f),TEXT}));
            title.setDuplicateParentStateEnabled(true);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setPadding(0,0,dp(16),0);
            key.addView(title);

            TextView what=new TextView(getContext());what.setText(label.equals(name)?group:label);what.setTextSize(11);what.setTextColor(MUTED);
            what.setMaxLines(2);what.setEllipsize(android.text.TextUtils.TruncateAt.END);what.setLineSpacing(0,0.95f);
            key.addView(what,new LayoutParams(-1,0,1));

            LinearLayout foot=new LinearLayout(getContext());foot.setOrientation(HORIZONTAL);foot.setGravity(Gravity.CENTER_VERTICAL);
            TextView tag=caption(ConsoleStyle.tag(group),ConsoleStyle.alpha(accent,0xd0));
            foot.addView(tag,new LayoutParams(0,-2,1));
            TextView chip=new TextView(getContext());chip.setText(keyLabel(combo));chip.setTextSize(11);chip.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
            chip.setTextColor(AMBER);chip.setSingleLine(true);chip.setPadding(dp(8),dp(1),dp(8),dp(2));
            chip.setBackground(new ConsoleStyle.Plate(getContext(),AMBER,4,false,false));chip.setDuplicateParentStateEnabled(true);
            foot.addView(chip);
            key.addView(foot);

            holdKey(key,combo);
            GridLayout.LayoutParams p=new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED,1f),GridLayout.spec(GridLayout.UNDEFINED,1f));
            p.width=0;p.height=dp(92);p.setMargins(dp(4),dp(4),dp(4),dp(4));grid.addView(key,p);
        }
        ScrollView scroll=new ScrollView(getContext());scroll.setVerticalScrollBarEnabled(false);scroll.addView(grid);return scroll;
    }

    private void holdKey(View key,String combo){
        key.setOnTouchListener((v,event)->{
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:v.setPressed(true);host.panelKeys(combo,true);v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);return true;
                case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:v.setPressed(false);host.panelKeys(combo,false);return true;
                default:return true;
            }
        });
    }

    /** The map keys in one row of small console buttons: name over the X3 key. */
    private View strip(JSONArray ids){
        LinearLayout row=new LinearLayout(getContext());row.setOrientation(HORIZONTAL);
        for(int i=0;ids!=null&&i<ids.length();i++){
            JSONObject action=actions==null?null:actions.optJSONObject(ids.optString(i));
            if(action==null)continue;
            String combo=action.optString("key"),name=action.optString("short"),label=action.optString("label",name);
            int accent=ConsoleStyle.accent(action.optString("group"));
            LinearLayout key=new LinearLayout(getContext());key.setOrientation(VERTICAL);key.setClickable(true);key.setGravity(Gravity.CENTER_VERTICAL);
            key.setBackground(new ConsoleStyle.Plate(getContext(),accent,8,true,false));key.setPadding(dp(11),dp(4),dp(20),dp(4));
            key.setContentDescription(name+", "+label+", key "+keyLabel(combo));
            TextView title=new TextView(getContext());title.setText(name);title.setTextSize(12);title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextColor(TEXT);title.setSingleLine(true);key.addView(title);
            TextView chip=new TextView(getContext());chip.setText(keyLabel(combo));chip.setTextSize(10);chip.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
            chip.setTextColor(AMBER);chip.setSingleLine(true);key.addView(chip);
            holdKey(key,combo);
            LayoutParams p=new LayoutParams(-2,-1);p.setMargins(dp(3),dp(3),dp(3),dp(3));row.addView(key,p);
        }
        HorizontalScrollView scroll=new HorizontalScrollView(getContext());scroll.setHorizontalScrollBarEnabled(false);scroll.addView(row);
        return scroll;
    }

    /** Drag to move X3's pointer, tap to click, two-finger tap for the right button. */
    private View touchpad(){
        LinearLayout column=new LinearLayout(getContext());column.setOrientation(VERTICAL);
        View pad=new View(getContext()){
            private float lastX,lastY,travel;private long downAt;private int fingers;
            private final Paint hint=new Paint(Paint.ANTI_ALIAS_FLAG),grid=new Paint(Paint.ANTI_ALIAS_FLAG);
            {setBackground(new ConsoleStyle.Plate(getContext(),CYAN,18,false,true));hint.setColor(MUTED);hint.setTextSize(dp(13));hint.setTextAlign(Paint.Align.CENTER);}
            @Override protected void onDraw(Canvas canvas){
                super.onDraw(canvas);
                float w=getWidth(),h=getHeight(),cx=w/2f,cy=h/2f,step=dp(32);
                grid.setStrokeWidth(1);grid.setColor(0x1839c8ff);
                for(float x=cx%step;x<w;x+=step)canvas.drawLine(x,dp(8),x,h-dp(8),grid);
                for(float y=cy%step;y<h;y+=step)canvas.drawLine(dp(8),y,w-dp(8),y,grid);
                grid.setColor(0x6039c8ff);grid.setStrokeWidth(dp(1));
                canvas.drawLine(cx-dp(18),cy,cx-dp(6),cy,grid);canvas.drawLine(cx+dp(6),cy,cx+dp(18),cy,grid);
                canvas.drawLine(cx,cy-dp(18),cx,cy-dp(6),grid);canvas.drawLine(cx,cy+dp(6),cx,cy+dp(18),grid);
                canvas.drawText("Touchpad · drag to move, tap to click, two fingers for right click",cx,h-dp(16),hint);
            }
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
        holdButton(row,"Left button",CYAN,()->host.panelMouse(1,true),()->host.panelMouse(1,false));
        holdButton(row,"Right button",CYAN,()->host.panelMouse(4,true),()->host.panelMouse(4,false));
        holdButton(row,"Scroll up",AMBER,()->host.panelWheel(1),null);
        holdButton(row,"Scroll down",AMBER,()->host.panelWheel(-1),null);
        column.addView(row);
        return column;
    }
    private void holdButton(LinearLayout row,String title,int accent,Runnable down,Runnable up){
        TextView b=new TextView(getContext());b.setText(title);b.setGravity(Gravity.CENTER);b.setTextSize(13);b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(TEXT);b.setClickable(true);b.setBackground(new ConsoleStyle.Plate(getContext(),accent,9,true,false));
        b.setOnTouchListener((v,event)->{
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN){v.setPressed(true);v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);down.run();}
            else if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL){v.setPressed(false);if(up!=null)up.run();}
            return true;
        });
        LayoutParams p=new LayoutParams(0,dp(60),1);p.setMargins(dp(2),dp(4),dp(2),0);row.addView(b,p);
    }

    static String keyLabel(String combo){
        return combo.replace("ShiftLeft+","Shift+").replace("ControlLeft","Ctrl").replace("AltLeft+","Alt+").replace("Key","").replace("Digit","")
            .replace("Period",".").replace("Comma",",").replace("Numpad","Num ").replace("Arrow","");
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private static JSONObject asset(Context context,String name){
        try(InputStream in=context.getAssets().open(name)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;while((n=in.read(b))>0&&out.size()<1<<20)out.write(b,0,n);
            return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
        }catch(Exception e){return new JSONObject();}
    }
}

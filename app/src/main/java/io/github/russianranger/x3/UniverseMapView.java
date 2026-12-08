package io.github.russianranger.x3;

import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * The second screen's universe map (0.1.20): every sector in its owner's colour, its name, the
 * gate links between sectors and what each holds. It is built by the runner (x3_universe.py) from
 * the game's own files, mods included, so it is the universe as the game defines it at a new
 * game, not live. Pinch to zoom, drag to pan, tap a sector for its details, double-tap to zoom
 * in there or back out. Drawn in the console style; no game artwork is used.
 */
final class UniverseMapView extends View {
    private static final int TEXT=ConsoleStyle.TEXT,MUTED=ConsoleStyle.MUTED,CYAN=ConsoleStyle.CYAN,AMBER=ConsoleStyle.AMBER;

    private static final class Sector {
        int x,y,race,suns,planets,stations,asteroids;String name;int[][] gates;
    }

    private final File source;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;
    private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG),line=new Paint(Paint.ANTI_ALIAS_FLAG),text=new Paint(Paint.ANTI_ALIAS_FLAG),
        small=new Paint(Paint.ANTI_ALIAS_FLAG),dashed=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape=new Path();
    private final float density;
    private List<Sector> sectors=Collections.emptyList();
    private int[][] links=new int[0][];
    private Map<Integer,String> races=new HashMap<>();
    private List<Integer> present=new ArrayList<>();
    private int columns=1,rows=1;
    private String message="Reading the universe map…";
    private long loadedStamp=-1;
    private boolean loading;
    private float zoom=1,panX,panY;
    private Sector selected;

    private final Runnable poll=new Runnable(){@Override public void run(){reload();handler.postDelayed(this,sectors.isEmpty()?3000:15000);}};

    UniverseMapView(Context context,File source){
        super(context);this.source=source;
        density=getResources().getDisplayMetrics().density;
        setBackground(new ConsoleStyle.Plate(context,CYAN,18,false,true));
        line.setStyle(Paint.Style.STROKE);line.setStrokeCap(Paint.Cap.ROUND);
        dashed.setStyle(Paint.Style.STROKE);dashed.setStrokeWidth(dp(1.2f));dashed.setPathEffect(new DashPathEffect(new float[]{dp(4),dp(4)},0));
        text.setColor(TEXT);text.setTypeface(Typeface.DEFAULT_BOLD);text.setTextAlign(Paint.Align.CENTER);
        small.setColor(MUTED);small.setTextSize(dp(11));
        scaler=new ScaleGestureDetector(context,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            @Override public boolean onScale(ScaleGestureDetector detector){zoomAround(zoom*detector.getScaleFactor(),detector.getFocusX(),detector.getFocusY());return true;}
        });
        gestures=new GestureDetector(context,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy){
                if(scaler.isInProgress()||b.getPointerCount()>1)return true;   // two fingers zoom
                panX-=dx;panY-=dy;clampPan();invalidate();return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e){
                Sector hit=sectorAt(e.getX(),e.getY());
                selected=hit==selected?null:hit;
                if(hit!=null)performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                invalidate();return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e){
                if(zoom>1.4f){zoom=1;panX=panY=0;}else zoomAround(3.2f,e.getX(),e.getY());
                invalidate();return true;
            }
        });
    }

    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();handler.post(poll);}
    @Override protected void onDetachedFromWindow(){handler.removeCallbacks(poll);super.onDetachedFromWindow();}

    /** Re-read the map file when it changes; parsing happens off the UI thread. */
    private void reload(){
        final long stamp=source.isFile()?source.lastModified():0;
        if(stamp==loadedStamp||loading)return;
        if(stamp==0){
            message="The map is built from your game files (mods included) when X3 starts with this version. Waiting for it…";
            loadedStamp=0;invalidate();return;
        }
        loading=true;
        new Thread(()->{
            String problem=null;List<Sector> found=new ArrayList<>();int[][] gateLinks=new int[0][];Map<Integer,String> names=new HashMap<>();int w=1,h=1;
            try{
                JSONObject map=new JSONObject(new String(Files.readAllBytes(source.toPath()),StandardCharsets.UTF_8));
                if(map.has("error"))problem="Map unavailable: "+map.optString("error");
                JSONArray list=map.optJSONArray("sectors");
                for(int i=0;list!=null&&i<list.length();i++){
                    JSONObject o=list.getJSONObject(i);Sector s=new Sector();
                    s.x=o.optInt("x");s.y=o.optInt("y");s.race=o.optInt("r");s.name=o.optString("name");
                    s.suns=o.optInt("suns");s.planets=o.optInt("planets");s.stations=o.optInt("stations");s.asteroids=o.optInt("asteroids");
                    JSONArray g=o.optJSONArray("gates");s.gates=new int[g==null?0:g.length()][];
                    // [kind, side, to x, to y]: kind 0-3 gate, 4 destroyed, 5-8 accelerator, 9+ hub gate; side 0-3 N S W E
                    for(int j=0;j<s.gates.length;j++){JSONArray e=g.getJSONArray(j);s.gates[j]=new int[]{e.optInt(0),e.optInt(1),e.optInt(2),e.optInt(3)};}
                    if(s.x<0||s.y<0||s.x>200||s.y>200)continue;
                    found.add(s);w=Math.max(w,s.x+1);h=Math.max(h,s.y+1);
                }
                JSONArray l=map.optJSONArray("links");gateLinks=new int[l==null?0:l.length()][];
                for(int i=0;i<gateLinks.length;i++){JSONArray e=l.getJSONArray(i);gateLinks[i]=new int[]{e.optInt(0),e.optInt(1),e.optInt(2),e.optInt(3),e.optInt(4)};}
                JSONObject r=map.optJSONObject("races");
                if(r!=null)for(Iterator<String> k=r.keys();k.hasNext();){String key=k.next();try{names.put(Integer.parseInt(key),r.optString(key));}catch(NumberFormatException ignored){}}
                if(found.isEmpty()&&problem==null)problem="The map file has no sectors.";
            }catch(Exception e){problem="Map unreadable: "+e.getMessage();}
            final String done=problem;final List<Sector> s=found;final int[][] g=gateLinks;final int cw=w,ch=h;
            post(()->{
                loading=false;loadedStamp=stamp;
                if(!s.isEmpty()){
                    sectors=s;links=g;races=names;columns=cw;rows=ch;
                    TreeMap<Integer,Integer> count=new TreeMap<>();
                    for(Sector x:s)count.merge(x.race,1,Integer::sum);
                    present=new ArrayList<>(count.keySet());
                    present.sort((a,b)->count.get(b)-count.get(a));
                    if(selected!=null){Sector again=null;for(Sector x:s)if(x.x==selected.x&&x.y==selected.y)again=x;selected=again;}
                }
                message=done;invalidate();
            });
        },"x3-universe-map").start();
    }

    static int raceColour(int race){
        switch(race){
            case 1:return 0xff4a8cff;   // Argon
            case 2:return 0xff35d07f;   // Boron
            case 3:return 0xffd35cff;   // Split
            case 4:return 0xff35d6e0;   // Paranid
            case 5:return 0xffffd23f;   // Teladi
            case 6:case 11:return 0xffff4848;   // Xenon
            case 7:return 0xffff6ab0;   // Kha'ak
            case 8:return 0xffc8603a;   // Pirates
            case 9:return 0xff9fb8ff;   // Goner
            case 17:return 0xffeef4ff;  // ATF
            case 18:return 0xffbfcce0;  // Terran
            case 19:return 0xffff9a3f;  // Yaki
            case 14:return 0xff6b7380;  // Unknown
            default:return 0xff8a96a8;  // unclaimed and the rest
        }
    }

    // ---- layout: the whole map fits at zoom 1, below the legend and above the info line ----
    private float top(){return dp(26);}
    private float bottom(){return getHeight()-dp(46);}   // the same with or without a selection, so the map holds still
    private float cell(){
        float w=getWidth()-dp(16),h=bottom()-top();
        return Math.max(1,Math.min(w/columns,h/rows))*zoom;
    }
    private float originX(){return (getWidth()-cell()*columns)/2f+panX;}
    private float originY(){return top()+(bottom()-top()-cell()*rows)/2f+panY;}
    private float centreX(int x){return originX()+(x+.5f)*cell();}
    private float centreY(int y){return originY()+(y+.5f)*cell();}

    private void zoomAround(float target,float fx,float fy){
        float next=Math.max(1,Math.min(8,target));
        float before=cell();
        float mapX=(fx-originX())/before,mapY=(fy-originY())/before;
        zoom=next;
        panX+=fx-(originX()+mapX*cell());panY+=fy-(originY()+mapY*cell());
        clampPan();invalidate();
    }
    private void clampPan(){
        float spareX=Math.max(0,(cell()*columns-(getWidth()-dp(16)))/2f)+dp(40),spareY=Math.max(0,(cell()*rows-(bottom()-top()))/2f)+dp(40);
        if(zoom<=1.001f){panX=panY=0;return;}
        panX=Math.max(-spareX,Math.min(spareX,panX));panY=Math.max(-spareY,Math.min(spareY,panY));
    }
    private Sector sectorAt(float px,float py){
        float c=cell();
        for(Sector s:sectors)if(Math.abs(px-centreX(s.x))<=c*.45f&&Math.abs(py-centreY(s.y))<=c*.45f)return s;
        return null;
    }

    @Override public boolean onTouchEvent(MotionEvent event){
        getParent().requestDisallowInterceptTouchEvent(true);
        scaler.onTouchEvent(event);
        gestures.onTouchEvent(event);
        return true;
    }

    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float w=getWidth(),h=getHeight();
        if(sectors.isEmpty()){
            drawWrapped(canvas,message==null?"":message,w/2f,h/2f-dp(10),w-dp(60),MUTED,dp(13));
            return;
        }
        canvas.save();
        canvas.clipRect(dp(6),top()-dp(2),w-dp(6),bottom());
        float c=cell(),half=c*.36f;
        // gate links: neighbours solid, long jumps dashed, accelerators amber
        for(int[] l:links){
            boolean near=Math.abs(l[0]-l[2])+Math.abs(l[1]-l[3])==1,toa=l[4]==1;
            Paint p=near?line:dashed;
            p.setStrokeWidth(near?Math.max(dp(1.5f),c*.05f):dp(1.2f));
            p.setColor(toa?0x90ffc46b:near?0x9039c8ff:0x6039c8ff);
            canvas.drawLine(centreX(l[0]),centreY(l[1]),centreX(l[2]),centreY(l[3]),p);
        }
        text.setTextSize(Math.max(dp(8),Math.min(dp(14),c*.15f)));
        boolean names=c>=dp(46);
        for(Sector s:sectors){
            float cx=centreX(s.x),cy=centreY(s.y);
            if(cx+half<0||cx-half>w||cy+half<0||cy-half>h)continue;
            int colour=raceColour(s.race);boolean on=s==selected;
            chamfered(cx-half,cy-half,cx+half,cy+half,half*.32f);
            fill.setStyle(Paint.Style.FILL);fill.setColor(ConsoleStyle.alpha(colour,on?0x70:0x34));canvas.drawPath(shape,fill);
            line.setColor(ConsoleStyle.alpha(colour,on?0xff:0xb0));line.setStrokeWidth(on?dp(2.2f):dp(1.2f));canvas.drawPath(shape,line);
            if(on){line.setColor(ConsoleStyle.alpha(colour,0x50));line.setStrokeWidth(dp(5));canvas.drawPath(shape,line);}
            // a short tick on each side with a gate: white, amber for an accelerator, none if destroyed
            line.setStrokeWidth(dp(2));
            float t=Math.min(dp(6),half*.4f);
            for(int[] g:s.gates){
                if(g[0]==4)continue;
                line.setColor(g[0]>=5&&g[0]<=8?AMBER:ConsoleStyle.alpha(TEXT,0xc0));
                switch(g[1]){
                    case 0:canvas.drawLine(cx-t,cy-half,cx+t,cy-half,line);break;
                    case 1:canvas.drawLine(cx-t,cy+half,cx+t,cy+half,line);break;
                    case 2:canvas.drawLine(cx-half,cy-t,cx-half,cy+t,line);break;
                    case 3:canvas.drawLine(cx+half,cy-t,cx+half,cy+t,line);break;
                    default:break;
                }
            }
            if(names&&s.name!=null&&!s.name.isEmpty())drawName(canvas,s.name,cx,cy,half*1.8f);
        }
        canvas.restore();
        drawLegend(canvas);
        drawInfo(canvas);
    }

    private void chamfered(float l,float t,float r,float b,float cut){
        shape.reset();
        shape.moveTo(l+cut,t);shape.lineTo(r,t);shape.lineTo(r,b-cut);shape.lineTo(r-cut,b);shape.lineTo(l,b);shape.lineTo(l,t+cut);shape.close();
    }

    /** Up to two centred lines, the second cut short with an ellipsis if it must be. */
    private void drawName(Canvas canvas,String name,float cx,float cy,float width){
        float size=text.getTextSize();
        String first=name,second=null;
        if(text.measureText(name)>width){
            int split=-1;
            for(int i=name.indexOf(' ');i>0;i=name.indexOf(' ',i+1)){if(text.measureText(name,0,i)<=width)split=i;else break;}
            if(split>0){first=name.substring(0,split);second=name.substring(split+1);}
            else{first=ellipsize(name,width);}
            if(second!=null&&text.measureText(second)>width)second=ellipsize(second,width);
        }
        float y=second==null?cy+size*.35f:cy-size*.2f;
        for(int pass=0;pass<2;pass++){
            float o=pass==0?dp(1):0;
            text.setColor(pass==0?0xc0000000:TEXT);
            canvas.drawText(first,cx+o,y+o,text);
            if(second!=null)canvas.drawText(second,cx+o,y+size*1.1f+o,text);
        }
    }
    private String ellipsize(String s,float width){
        if(text.measureText(s)<=width)return s;
        int n=s.length();
        while(n>1&&text.measureText(s.substring(0,n)+"…")>width)n--;
        return s.substring(0,n)+"…";
    }

    private void drawLegend(Canvas canvas){
        float x=dp(14),y=dp(17);
        small.setTextSize(dp(10.5f));small.setTypeface(Typeface.DEFAULT_BOLD);small.setLetterSpacing(.06f);
        small.setColor(CYAN);canvas.drawText("UNIVERSE",x,y,small);
        x+=small.measureText("UNIVERSE")+dp(12);
        small.setTypeface(Typeface.DEFAULT);
        for(int race:present){
            String name=races.containsKey(race)?races.get(race):("Race "+race);
            float need=dp(14)+small.measureText(name)+dp(10);
            if(x+need>getWidth()-dp(14))break;
            fill.setStyle(Paint.Style.FILL);fill.setColor(raceColour(race));
            canvas.drawRect(x,y-dp(8),x+dp(9),y+dp(1),fill);
            small.setColor(MUTED);canvas.drawText(name,x+dp(13),y,small);
            x+=need;
        }
    }

    private void drawInfo(Canvas canvas){
        float y=getHeight()-dp(11);
        small.setTypeface(Typeface.DEFAULT);small.setLetterSpacing(0);
        if(selected==null){
            small.setTextSize(dp(10.5f));small.setColor(MUTED);
            String hint=message!=null?message:"Tap a sector · pinch or double-tap to zoom · from your game files, not live";
            canvas.drawText(ellipsize(hint,getWidth()-dp(28),small),dp(14),y,small);
            return;
        }
        Sector s=selected;
        String owner=races.containsKey(s.race)?races.get(s.race):("race "+s.race);
        StringBuilder gates=new StringBuilder();
        for(int[] g:s.gates){
            if(gates.length()>0)gates.append(' ');
            gates.append(g[0]==4?"×":g[0]>=5&&g[0]<=8?"TOA ":g[0]>=9?"hub ":"").append(g[1]>=0&&g[1]<4?"NSWE".charAt(g[1]):'?');
        }
        small.setTextSize(dp(13));small.setTypeface(Typeface.DEFAULT_BOLD);small.setColor(raceColour(s.race));
        String title=(s.name==null||s.name.isEmpty()?"Sector "+s.x+","+s.y:s.name).toUpperCase(Locale.ROOT);
        canvas.drawText(ellipsize(title,getWidth()*.5f,small),dp(14),y-dp(17),small);
        small.setTextSize(dp(11));small.setTypeface(Typeface.DEFAULT);small.setColor(TEXT);
        String detail=owner+"  ·  "+s.x+", "+s.y+"  ·  "+plural(s.suns,"sun")+", "+plural(s.planets,"planet")+", "
            +plural(s.stations,"station")+", "+plural(s.asteroids,"asteroid")+"  ·  "+plural(s.gates.length,"gate")+(gates.length()>0?" ("+gates+")":"");
        canvas.drawText(ellipsize(detail,getWidth()-dp(28),small),dp(14),y,small);
    }
    private static String plural(int n,String word){return n+" "+word+(n==1?"":"s");}
    private static String ellipsize(String s,float width,Paint paint){
        if(paint.measureText(s)<=width)return s;
        int n=s.length();
        while(n>1&&paint.measureText(s.substring(0,n)+"…")>width)n--;
        return s.substring(0,n)+"…";
    }

    private void drawWrapped(Canvas canvas,String message,float cx,float cy,float width,int colour,float size){
        small.setTextSize(size);small.setColor(colour);small.setTypeface(Typeface.DEFAULT);small.setLetterSpacing(0);
        List<String> lines=new ArrayList<>();StringBuilder current=new StringBuilder();
        for(String word:message.split(" ")){
            String next=current.length()==0?word:current+" "+word;
            if(small.measureText(next)>width&&current.length()>0){lines.add(current.toString());current=new StringBuilder(word);}
            else current=new StringBuilder(next);
        }
        if(current.length()>0)lines.add(current.toString());
        float y=cy-(lines.size()-1)*size*.65f;
        for(String l:lines){canvas.drawText(l,cx-small.measureText(l)/2f,y,small);y+=size*1.3f;}
    }

    private float dp(float value){return value*density;}
}

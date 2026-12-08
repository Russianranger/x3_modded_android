package io.github.russianranger.x3;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;

/**
 * The second screen's look (0.1.18): ship-console buttons in the spirit of X3's cockpit and
 * menus, drawn in code. Dark steel panels with chamfered corners, a bevel along the top edge,
 * faint scanlines, an outline in the group's colour, a status strip and an indicator light that
 * lights while the button is held. No game artwork is used.
 */
final class ConsoleStyle {
    private ConsoleStyle(){}

    static final int TEXT=0xffe8f6ff,MUTED=0xff8fa6ba,AMBER=0xffffc46b,CYAN=0xff39c8ff;

    /** Accent colour and short tag for a keymap group. */
    static int accent(String group){
        switch(group==null?"":group){
            case "Targeting":return 0xffff5d5d;
            case "Weapons":return 0xffff7b39;
            case "Fleet":return 0xff7dff8a;
            case "Information":return 0xff6fb6ff;
            case "Views":return 0xffb58cff;
            case "Interface":case "Game":return AMBER;
            default:return CYAN;
        }
    }
    static String tag(String group){
        switch(group==null?"":group){
            case "Navigation":return "NAV";
            case "Flight":return "FLT";
            case "Targeting":return "TGT";
            case "Weapons":return "WPN";
            case "Fleet":return "FLEET";
            case "Information":return "INFO";
            case "Views":return "VIEW";
            case "Interface":return "UI";
            case "Game":return "GAME";
            default:return group==null?"":group.toUpperCase(java.util.Locale.ROOT);
        }
    }

    static int mix(int a,int b,float t){
        return Color.argb(Math.round(Color.alpha(a)+(Color.alpha(b)-Color.alpha(a))*t),Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*t),
            Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*t),Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*t));
    }
    static int alpha(int color,int alpha){return (color&0x00ffffff)|(alpha<<24);}

    /**
     * A console button or panel. Pressed (or lit, for the open tab) it brightens, its outline
     * glows and its light comes on.
     */
    static final class Plate extends Drawable {
        private final float density;
        private final int accent;
        private final float cut,small;
        private final boolean light,strip;
        private boolean pressed,lit;
        private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG),line=new Paint(Paint.ANTI_ALIAS_FLAG),dot=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outline=new Path(),inner=new Path();
        private final RectF box=new RectF();

        Plate(Context context,int accent,int cutDp,boolean light,boolean strip){
            density=context.getResources().getDisplayMetrics().density;
            this.accent=accent;this.cut=cutDp*density;this.small=3*density;this.light=light;this.strip=strip;
            line.setStyle(Paint.Style.STROKE);line.setStrokeJoin(Paint.Join.MITER);
        }
        void setLit(boolean on){if(lit!=on){lit=on;invalidateSelf();}}

        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] state){
            boolean down=false;
            for(int s:state)if(s==android.R.attr.state_pressed)down=true;
            if(down==pressed)return false;
            pressed=down;invalidateSelf();return true;
        }
        @Override protected void onBoundsChange(Rect bounds){
            float m=2.5f*density;
            box.set(bounds.left+m,bounds.top+m,bounds.right-m,bounds.bottom-m);
            chamfer(outline,box,cut,small);
            RectF in=new RectF(box);in.inset(3*density,3*density);
            chamfer(inner,in,Math.max(0,cut-2*density),Math.max(0,small-density));
        }
        private static void chamfer(Path p,RectF r,float big,float little){
            p.reset();
            p.moveTo(r.left+big,r.top);p.lineTo(r.right-little,r.top);p.lineTo(r.right,r.top+little);
            p.lineTo(r.right,r.bottom-big);p.lineTo(r.right-big,r.bottom);p.lineTo(r.left+little,r.bottom);
            p.lineTo(r.left,r.bottom-little);p.lineTo(r.left,r.top+big);p.close();
        }

        @Override public void draw(Canvas canvas){
            if(box.isEmpty())return;
            boolean on=pressed||lit;
            // a little translucent, so the circuit board behind shows through faintly
            int top=on?mix(0xe0142231,accent,pressed?0.45f:0.3f):0xd8142231,bottom=on?mix(0xe80a121b,accent,0.12f):0xe00a121b;
            fill.setShader(new LinearGradient(0,box.top,0,box.bottom,top,bottom,Shader.TileMode.CLAMP));
            canvas.drawPath(outline,fill);
            fill.setShader(null);

            int save=canvas.save();
            canvas.clipPath(outline);
            // scanlines, like a console display
            line.setStrokeWidth(1);line.setColor(0x07ffffff);
            for(float y=box.top+2*density;y<box.bottom;y+=4*density)canvas.drawLine(box.left,y,box.right,y,line);
            // bevel: light along the top, shade along the bottom
            line.setStrokeWidth(density);
            line.setColor(on?0x55ffffff:0x30ffffff);canvas.drawLine(box.left+cut,box.top+density,box.right-small,box.top+density,line);
            line.setColor(0x60000000);canvas.drawLine(box.left+small,box.bottom-density,box.right-cut,box.bottom-density,line);
            canvas.restoreToCount(save);

            // inner frame
            line.setStrokeWidth(Math.max(1,0.75f*density));line.setColor(alpha(accent,on?0x50:0x22));canvas.drawPath(inner,line);
            // outline, with a glow when on
            if(on){
                line.setStrokeWidth(5*density);line.setColor(alpha(accent,0x26));canvas.drawPath(outline,line);
                line.setStrokeWidth(3*density);line.setColor(alpha(accent,0x48));canvas.drawPath(outline,line);
            }
            line.setStrokeWidth(1.4f*density);line.setColor(alpha(accent,on?0xff:0x90));canvas.drawPath(outline,line);

            if(strip){
                // status strip at the lower left, slanted like the corner cut
                Path s=new Path();float y=box.bottom-5*density,x=box.left+small+5*density,w=22*density,h=2.5f*density;
                s.moveTo(x+h,y);s.lineTo(x+w+h,y);s.lineTo(x+w,y+h);s.lineTo(x,y+h);s.close();
                dot.setColor(alpha(accent,on?0xff:0x99));canvas.drawPath(s,dot);
            }
            if(light){
                float cx=box.right-small-8*density,cy=box.top+small+6*density;
                if(on){dot.setColor(alpha(accent,0x40));canvas.drawCircle(cx,cy,7*density,dot);}
                dot.setColor(on?mix(accent,0xffffffff,0.35f):alpha(accent,0x45));canvas.drawCircle(cx,cy,3*density,dot);
                dot.setColor(on?0xccffffff:0x40000000);canvas.drawCircle(cx-density,cy-density,1.1f*density,dot);
            }
        }
        @Override public void setAlpha(int alpha){fill.setAlpha(alpha);line.setAlpha(alpha);dot.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){fill.setColorFilter(filter);line.setColorFilter(filter);dot.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }

    /**
     * The panel's backdrop (0.1.19): a dark ship console with a circuit board behind the keys.
     * Traces, vias, chips and labels are drawn once into a bitmap; on top of it, light pulses run
     * along random traces, a data bus streams now and then, and indicator lights flash or
     * breathe. It redraws at most 20 times a second, only while the panel is on screen, and not
     * at all when the animation is turned off (Options > Second screen).
     */
    static final class Backdrop extends Drawable implements Runnable {
        private static final long FRAME_MS=50;
        private final float density;
        private final boolean animated;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG),glow=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final java.util.Random random=new java.util.Random();
        private final java.util.ArrayList<float[]> traces=new java.util.ArrayList<>();
        private final java.util.ArrayList<Pulse> pulses=new java.util.ArrayList<>();
        private final java.util.ArrayList<Led> leds=new java.util.ArrayList<>();
        private float[][] bus;
        private float busStart=-1;
        private Bitmap board;
        private long last,nextPulse,nextBus;
        private boolean running;

        private static final class Pulse{float[] path;float at,speed,length;int color;}
        private static final class Led{float x,y;int color;boolean breathe;long onUntil,nextFlash;float phase;}

        Backdrop(Context context,boolean animated){density=context.getResources().getDisplayMetrics().density;this.animated=animated;}
        Backdrop(Context context){this(context,false);}

        void start(){if(animated&&!running){running=true;last=android.os.SystemClock.uptimeMillis();scheduleSelf(this,last+FRAME_MS);}}
        void stop(){running=false;unscheduleSelf(this);}
        @Override public void run(){
            if(!running)return;
            invalidateSelf();
            scheduleSelf(this,android.os.SystemClock.uptimeMillis()+FRAME_MS);
        }

        @Override protected void onBoundsChange(Rect bounds){
            super.onBoundsChange(bounds);
            if(bounds.width()<=0||bounds.height()<=0)return;
            build(bounds.width(),bounds.height());
        }

        /** Lay out the board: the same board for the same size, so it does not change on reopening. */
        private void build(int w,int h){
            java.util.Random r=new java.util.Random(w*31L+h);
            traces.clear();leds.clear();pulses.clear();
            board=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(board);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new LinearGradient(0,0,0,h,0xff050d18,0xff020509,Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);p.setShader(null);
            // faint navigation grid
            p.setStrokeWidth(1);p.setColor(0x0b39c8ff);
            float step=28*density;
            for(float x=0;x<w;x+=step)c.drawLine(x,0,x,h,p);
            for(float y=0;y<h;y+=step)c.drawLine(0,y,w,y,p);
            // traces on a 14 dp lattice: straight runs with 45-degree bends, like a circuit board
            float g=14*density;
            int cols=(int)(w/g),rows=(int)(h/g);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            for(int t=0;t<Math.max(24,cols*rows/38);t++){
                float x=(1+r.nextInt(Math.max(1,cols-1)))*g,y=(1+r.nextInt(Math.max(1,rows-1)))*g;
                int dir=r.nextInt(4),segments=2+r.nextInt(4);
                float[] path=new float[2*(segments+1)];path[0]=x;path[1]=y;
                for(int s=1;s<=segments;s++){
                    int run=2+r.nextInt(7);
                    float dx=dir==0?1:dir==2?-1:0,dy=dir==1?1:dir==3?-1:0;
                    if(s%2==0&&r.nextBoolean()){ // a 45-degree jog
                        if(dx!=0)dy=r.nextBoolean()?1:-1;else dx=r.nextBoolean()?1:-1;run=1+r.nextInt(3);
                    }
                    x=Math.max(g,Math.min(w-g,x+dx*run*g));y=Math.max(g,Math.min(h-g,y+dy*run*g));
                    path[2*s]=x;path[2*s+1]=y;
                    if(r.nextInt(3)==0)dir=(dir+(r.nextBoolean()?1:3))%4;
                }
                traces.add(path);
                p.setStrokeWidth((r.nextInt(4)==0?2.2f:1.3f)*density);p.setColor(0x2a2bb5e8);
                Path line=new Path();line.moveTo(path[0],path[1]);
                for(int i=2;i<path.length;i+=2)line.lineTo(path[i],path[i+1]);
                c.drawPath(line,p);
                // vias at both ends
                p.setStrokeWidth(density);p.setColor(0x4a39c8ff);
                c.drawCircle(path[0],path[1],2.6f*density,p);c.drawCircle(path[path.length-2],path[path.length-1],2.6f*density,p);
            }
            // a few chips with pins and silkscreen labels
            String[] labels={"NAV-BUS","PWR","SHLD","COMM","SETA","FCS","LIFE-SUP","DRIVE"};
            Paint text=new Paint(Paint.ANTI_ALIAS_FLAG);text.setColor(0x3c8fd6ff);text.setTextSize(8*density);
            text.setTypeface(Typeface.create(Typeface.MONOSPACE,Typeface.BOLD));text.setLetterSpacing(0.1f);
            for(int k=0;k<5;k++){
                float cw=(40+r.nextInt(50))*density,ch=(22+r.nextInt(26))*density;
                float cx=r.nextFloat()*(w-cw-2*g)+g,cy=r.nextFloat()*(h-ch-2*g)+g;
                p.setStyle(Paint.Style.FILL);p.setColor(0xff071420);c.drawRect(cx,cy,cx+cw,cy+ch,p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(density);p.setColor(0x3539c8ff);c.drawRect(cx,cy,cx+cw,cy+ch,p);
                p.setColor(0x302bb5e8);
                for(float px=cx+5*density;px<cx+cw-3*density;px+=6*density){c.drawLine(px,cy,px,cy-4*density,p);c.drawLine(px,cy+ch,px,cy+ch+4*density,p);}
                c.drawText(labels[(k+r.nextInt(labels.length))%labels.length],cx+4*density,cy+ch/2+3*density,text);
                Led led=new Led();led.x=cx+cw-6*density;led.y=cy+6*density;led.color=r.nextBoolean()?0xff7dff8a:0xffffc46b;led.breathe=r.nextBoolean();led.phase=r.nextFloat()*6.28f;
                leds.add(led);
            }
            // loose indicator lights
            int[] colours={0xffff5d5d,0xff39c8ff,0xffffc46b,0xff7dff8a};
            for(int k=0;k<9;k++){
                Led led=new Led();led.x=(1+r.nextInt(Math.max(1,cols-1)))*g;led.y=(1+r.nextInt(Math.max(1,rows-1)))*g;
                led.color=colours[r.nextInt(colours.length)];led.breathe=r.nextInt(4)==0;led.phase=r.nextFloat()*6.28f;
                led.nextFlash=r.nextInt(6000);leds.add(led);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(density);p.setColor(0x30ffffff);c.drawCircle(led.x,led.y,3.4f*density,p);
            }
            // a data bus: four parallel traces across the board
            float by=(rows/3+r.nextInt(Math.max(1,rows/3)))*g;
            bus=new float[4][];
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.2f*density);p.setColor(0x222bb5e8);
            for(int b=0;b<4;b++){
                float y0=by+b*4*density;
                bus[b]=new float[]{0,y0,w*0.42f,y0,w*0.42f+12*density,y0-12*density,w,y0-12*density};
                Path line=new Path();line.moveTo(bus[b][0],bus[b][1]);
                for(int i=2;i<bus[b].length;i+=2)line.lineTo(bus[b][i],bus[b][i+1]);
                c.drawPath(line,p);
            }
            long now=android.os.SystemClock.uptimeMillis();nextPulse=now+400;nextBus=now+3000+r.nextInt(5000);
        }

        @Override public void draw(Canvas canvas){
            Rect b=getBounds();
            if(board==null||board.getWidth()!=b.width()||board.getHeight()!=b.height())build(b.width(),b.height());
            if(board==null)return;
            canvas.drawBitmap(board,b.left,b.top,null);
            if(!animated)return;
            long now=android.os.SystemClock.uptimeMillis();
            float dt=Math.min(0.2f,(now-last)/1000f);last=now;
            // new pulses: about one a second, at most five at a time
            if(now>=nextPulse&&!traces.isEmpty()){
                if(pulses.size()<5){
                    Pulse pulse=new Pulse();pulse.path=traces.get(random.nextInt(traces.size()));pulse.length=length(pulse.path);
                    pulse.speed=(70+random.nextInt(90))*density;pulse.color=random.nextInt(5)==0?0xffffc46b:0xff39c8ff;
                    if(random.nextBoolean())pulse.path=reversed(pulse.path);
                    pulses.add(pulse);
                }
                nextPulse=now+500+random.nextInt(1300);
            }
            glow.setStyle(Paint.Style.FILL);
            for(java.util.Iterator<Pulse> it=pulses.iterator();it.hasNext();){
                Pulse pulse=it.next();pulse.at+=pulse.speed*dt;
                if(pulse.at>pulse.length+30*density){it.remove();continue;}
                drawPulse(canvas,pulse.path,pulse.at,pulse.color,b);
            }
            // the bus streams every so often: dashes running along all four lines
            if(busStart<0&&now>=nextBus){busStart=0;}
            if(busStart>=0&&bus!=null){
                busStart+=dt;
                float travel=busStart*260*density;
                for(int k=0;k<bus.length;k++)
                    for(int d=0;d<3;d++)drawPulse(canvas,bus[k],travel-d*26*density-k*6*density,0xff39c8ff,b);
                if(travel>length(bus[0])+120*density){busStart=-1;nextBus=now+6000+random.nextInt(9000);}
            }
            for(Led led:leds){
                float level;
                if(led.breathe)level=0.25f+0.75f*(0.5f+0.5f*(float)Math.sin(now/900.0+led.phase));
                else{
                    if(now>=led.nextFlash){led.onUntil=now+80+random.nextInt(220);led.nextFlash=now+1500+random.nextInt(7000);}
                    level=now<led.onUntil?1f:0.12f;
                }
                glow.setColor(alpha(led.color,(int)(0x50*level)));canvas.drawCircle(b.left+led.x,b.top+led.y,6.5f*density*(0.6f+0.4f*level),glow);
                glow.setColor(alpha(led.color,(int)(40+215*level)));canvas.drawCircle(b.left+led.x,b.top+led.y,2.2f*density,glow);
            }
        }

        /** A bright head with a fading tail, at distance at along the path. */
        private void drawPulse(Canvas canvas,float[] path,float at,int color,Rect b){
            float tail=34*density;
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
            float[] prev=null;
            for(int s=0;s<=6;s++){
                float[] point=pointAt(path,at-tail*s/6f);
                if(point==null){prev=null;continue;}
                if(prev!=null){
                    int a=(int)(0xd0*(1f-s/7f));
                    paint.setStrokeWidth((2.4f-1.4f*s/6f)*density);paint.setColor(alpha(color,a));
                    canvas.drawLine(b.left+prev[0],b.top+prev[1],b.left+point[0],b.top+point[1],paint);
                }
                prev=point;
            }
            float[] head=pointAt(path,at);
            if(head!=null){
                glow.setColor(alpha(color,0x40));canvas.drawCircle(b.left+head[0],b.top+head[1],6*density,glow);
                glow.setColor(mix(color,0xffffffff,0.5f));canvas.drawCircle(b.left+head[0],b.top+head[1],1.8f*density,glow);
            }
        }
        private static float length(float[] path){float total=0;for(int i=2;i<path.length;i+=2)total+=(float)Math.hypot(path[i]-path[i-2],path[i+1]-path[i-1]);return total;}
        private static float[] reversed(float[] path){float[] out=new float[path.length];for(int i=0;i<path.length;i+=2){out[i]=path[path.length-2-i];out[i+1]=path[path.length-1-i];}return out;}
        private static float[] pointAt(float[] path,float distance){
            if(distance<0)return null;
            for(int i=2;i<path.length;i+=2){
                float seg=(float)Math.hypot(path[i]-path[i-2],path[i+1]-path[i-1]);
                if(distance<=seg&&seg>0){float t=distance/seg;return new float[]{path[i-2]+(path[i]-path[i-2])*t,path[i-1]+(path[i+1]-path[i-1])*t};}
                distance-=seg;
            }
            return null;
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.OPAQUE;}
    }
}

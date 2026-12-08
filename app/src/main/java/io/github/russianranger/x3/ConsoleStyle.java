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
            int top=on?mix(0xff142231,accent,pressed?0.45f:0.3f):0xff142231,bottom=on?mix(0xff0a121b,accent,0.12f):0xff0a121b;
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

    /** The panel's backdrop: deep blue with a faint navigation grid. */
    static final class Backdrop extends Drawable {
        private final float density;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Backdrop(Context context){density=context.getResources().getDisplayMetrics().density;}
        @Override public void draw(Canvas canvas){
            Rect b=getBounds();
            paint.setShader(new LinearGradient(0,b.top,0,b.bottom,0xff061424,0xff02060b,Shader.TileMode.CLAMP));
            canvas.drawRect(b,paint);paint.setShader(null);
            paint.setStrokeWidth(1);paint.setColor(0x0e39c8ff);
            float step=28*density;
            for(float x=b.left;x<b.right;x+=step)canvas.drawLine(x,b.top,x,b.bottom,paint);
            for(float y=b.top;y<b.bottom;y+=step)canvas.drawLine(b.left,y,b.right,y,paint);
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.OPAQUE;}
    }
}

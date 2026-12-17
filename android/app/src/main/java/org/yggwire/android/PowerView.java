package org.yggwire.android;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class PowerView extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    boolean active,busy;
    PowerView(Context context){super(context);setClickable(true);setFocusable(true);setContentDescription("Включить или отключить VPN");}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);float w=getWidth(),h=getHeight(),s=Math.min(w,h),cx=w/2,cy=h/2;
        p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(16,39,41));canvas.drawCircle(cx,cy,s*.49f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.009f);p.setColor(Color.rgb(45,198,179));canvas.drawCircle(cx,cy,s*.40f,p);
        p.setStyle(Paint.Style.FILL);p.setColor(active?Color.rgb(23,77,71):Color.rgb(19,59,56));canvas.drawCircle(cx,cy,s*.395f,p);
        p.setColor(Color.rgb(70,229,207));p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(s*.022f);p.setStrokeCap(Paint.Cap.ROUND);
        RectF arc=new RectF(cx-s*.12f,cy-s*.17f,cx+s*.12f,cy+s*.07f);canvas.drawArc(arc,-50,280,false,p);canvas.drawLine(cx,cy-s*.22f,cx,cy-s*.09f,p);
        p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(s*.063f);p.setColor(Color.rgb(215,248,241));
        canvas.drawText(busy?"Отменить":active?"Отключить":"Подключить",cx,cy+s*.26f,p);
    }
    @Override public boolean performClick(){super.performClick();return true;}
}

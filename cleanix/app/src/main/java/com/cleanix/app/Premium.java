package com.cleanix.app;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import java.util.*;
public final class Premium {
 static final int[] COLORS={0xff059b80,0xff5e93df,0xfff6b55c,0xff9a83d9,0xffef8c91,0xff85bfb3};
 static GradientDrawable gradient(int a,int b,int r){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{a,b});g.setCornerRadius(r);return g;}
 static Drawable button(boolean primary){GradientDrawable g=gradient(primary?0xff14aa86:0xfff8fffc,primary?0xff08745e:0xffe4f2eb,28);g.setStroke(1,primary?0xff08745e:0xffdceae2);return new RippleDrawable(ColorStateList.valueOf(primary?0x33ffffff:0x20087d65),g,null);}
 static Drawable hero(){return gradient(0xff13a788,0xff08604f,42);}
 static Drawable card(){GradientDrawable d=gradient(0xffffffff,0xfffafcfb,26);d.setStroke(1,0xffdce9e2);return d;}
 static class Donut extends View{
  final long[] values;final int[] colors;final String title,sub;final int fg;final Paint p=new Paint(3);
  Donut(Context c,long[] v,int[] co,String t,String s,int color){super(c);values=v.clone();colors=co.clone();title=t;sub=s;fg=color;setContentDescription(t+" "+s);}
  @Override protected void onDraw(Canvas c){super.onDraw(c);float cx=getWidth()/2f,cy=getHeight()/2f,dim=Math.min(getWidth(),getHeight());float stroke=dim*.13f,r=dim*.42f;RectF box=new RectF(cx-r,cy-r,cx+r,cy+r);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(stroke);p.setColor(0x3379948b);c.drawOval(box,p);long sum=0;for(long x:values)sum+=Math.max(0,x);float start=-90;if(sum>0)for(int i=0;i<values.length;i++){if(values[i]<=0)continue;float sweep=360f*values[i]/sum;p.setColor(colors[i%colors.length]);c.drawArc(box,start,sweep,false,p);start+=sweep;}p.setStyle(Paint.Style.FILL);p.setColor(fg);p.setTypeface(Typeface.create("sans-serif-medium",0));p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dim*.20f);while(p.measureText(title)>dim*.69f&&p.getTextSize()>8)p.setTextSize(p.getTextSize()-1);c.drawText(title,cx,cy+dim*.01f,p);p.setTypeface(Typeface.DEFAULT);p.setTextSize(dim*.10f);c.drawText(sub,cx,cy+dim*.16f,p);}
 }
 static class Trend extends View{
  final ArrayList<Long> values;final ArrayList<String> dates;final Paint p=new Paint(3);
  Trend(Context c,List<Long> v,List<String> d){super(c);values=new ArrayList<>(v);dates=new ArrayList<>(d);setContentDescription("Free storage trend");setBackground(card());}
  @Override protected void onDraw(Canvas c){super.onDraw(c);if(values.isEmpty())return;float den=getResources().getDisplayMetrics().density,l=16*den,r=getWidth()-16*den,t=20*den,b=getHeight()-29*den;long min=Collections.min(values),max=Collections.max(values);long range=Math.max(1,max-min);p.setStrokeWidth(1);p.setColor(0xffe2ece6);for(int i=0;i<3;i++)c.drawLine(l,t+(b-t)*i/2,r,t+(b-t)*i/2,p);Path path=new Path();for(int i=0;i<values.size();i++){float x=values.size()==1?(l+r)/2:l+(r-l)*i/(values.size()-1),y=min==max?(t+b)/2:b-(b-t)*(float)(values.get(i)-min)/range;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);p.setColor(0xff087d65);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,3*den,p);}p.setColor(0xff087d65);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f*den);c.drawPath(path,p);p.setStyle(Paint.Style.FILL);p.setColor(0xff60766e);p.setTextSize(11*den);p.setTextAlign(Paint.Align.LEFT);c.drawText(dates.get(0),l,getHeight()-9*den,p);if(dates.size()>1){p.setTextAlign(Paint.Align.RIGHT);c.drawText(dates.get(dates.size()-1),r,getHeight()-9*den,p);}}
 }
}

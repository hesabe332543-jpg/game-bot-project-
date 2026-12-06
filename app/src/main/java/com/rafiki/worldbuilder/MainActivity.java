package com.rafiki.worldbuilder;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    LinearLayout root, bar;
    WorldView world;
    ArrayList<File> assets = new ArrayList<>();
    ArrayList<Placed> placed = new ArrayList<>();
    File projectDir;
    File selected;
    int cell=72;
    TextView status;
    static class Placed {
        String path; float x,y; int w=1,h=1;
        Placed(String p,float a,float b){path=p;x=a;y=b;}
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        projectDir=new File(getFilesDir(),"my_world");
        if(!projectDir.exists()) projectDir.mkdirs();
        buildUi();
    }
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density);}
    TextView button(String text,Runnable action){
        TextView t=new TextView(this); t.setText(text); t.setTextColor(Color.WHITE); t.setTextSize(14);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(12),dp(10),dp(12),dp(10));
        t.setBackgroundColor(Color.rgb(22,55,68));
        t.setOnClickListener(v->action.run()); return t;
    }
    void buildUi(){
        root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(Color.rgb(13,20,27));
        TextView title=new TextView(this); title.setText("رفيقي | صانع العوالم"); title.setTextColor(Color.WHITE); title.setTextSize(21); title.setGravity(Gravity.CENTER); title.setPadding(0,dp(16),0,dp(16)); root.addView(title);
        HorizontalScrollView hsv=new HorizontalScrollView(this); bar=new LinearLayout(this); bar.setOrientation(0);
        bar.addView(button("استيراد ZIP",()->pickZip()));
        bar.addView(button("إضافة صورة",()->pickImage()));
        bar.addView(button("تكرار",()->duplicate()));
        bar.addView(button("حذف",()->deleteSelected()));
        bar.addView(button("حفظ العالم",()->saveWorld()));
        bar.addView(button("تصدير ZIP",()->exportZip()));
        hsv.addView(bar); root.addView(hsv);
        world=new WorldView(this); root.addView(world,new LinearLayout.LayoutParams(-1,0,1));
        status=new TextView(this); status.setTextColor(Color.rgb(102,240,255)); status.setText("استورد صورك، ثم اختر عنصرًا وضعه على الخريطة."); status.setPadding(dp(10),dp(8),dp(10),dp(8)); root.addView(status);
        setContentView(root);
    }
    void note(String s){status.setText(s);}
    void pickZip(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("application/zip");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,10);}
    void pickImage(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,11);}
    @Override protected void onActivityResult(int r,int c,Intent d){
        super.onActivityResult(r,c,d); if(c!=RESULT_OK||d==null)return;
        Uri u=d.getData(); if(u==null)return;
        try{
            if(r==10){int n=unzip(u);note("تم استيراد "+n+" ملفًا. اختر صورة من قائمة العناصر.");showAssets();}
            if(r==11){File f=copyUri(u,"image_"+System.currentTimeMillis()+".png");addAsset(f);}
        }catch(Exception e){note("تعذر فتح الملف: "+e.getMessage());}
    }
    File copyUri(Uri u,String name)throws Exception{
        File out=new File(projectDir,name); InputStream in=getContentResolver().openInputStream(u); FileOutputStream o=new FileOutputStream(out);
        byte[] buf=new byte[8192];int n;while((n=in.read(buf))>0)o.write(buf,0,n);in.close();o.close();return out;
    }
    int unzip(Uri u)throws Exception{
        InputStream raw=getContentResolver().openInputStream(u); ZipInputStream zin=new ZipInputStream(new BufferedInputStream(raw)); ZipEntry e;int count=0;
        while((e=zin.getNextEntry())!=null){
            String name=e.getName(); if(name.startsWith("/")||name.contains("..")){zin.closeEntry();continue;}
            if(!e.isDirectory() && (name.toLowerCase().endsWith(".png")||name.toLowerCase().endsWith(".jpg")||name.toLowerCase().endsWith(".jpeg")||name.toLowerCase().endsWith(".webp")||name.toLowerCase().endsWith(".json")||name.toLowerCase().endsWith(".ase")||name.toLowerCase().endsWith(".tmx"))){
                File f=new File(projectDir,name); File parent=f.getParentFile();if(!parent.exists())parent.mkdirs();
                FileOutputStream o=new FileOutputStream(f);byte[] buf=new byte[8192];int n;while((n=zin.read(buf))>0)o.write(buf,0,n);o.close();count++;
            } zin.closeEntry();
        } zin.close();scanAssets();return count;
    }
    void scanAssets(){assets.clear();scan(projectDir); }
    void scan(File f){File[] fs=f.listFiles();if(fs==null)return;for(File x:fs){if(x.isDirectory())scan(x);else if(x.getName().matches("(?i).*\\.(png|jpg|jpeg|webp)$"))assets.add(x);}}
    void addAsset(File f){if(!assets.contains(f))assets.add(f);selected=f;placed.add(new Placed(rel(f),2,2));world.invalidate();note("تمت إضافة الصورة إلى العالم.");}
    String rel(File f){return projectDir.toURI().relativize(f.toURI()).getPath();}
    void showAssets(){
        scanAssets(); if(assets.isEmpty()){note("لم أجد صورًا مدعومة داخل ZIP.");return;}
        String[] names=new String[assets.size()];for(int i=0;i<assets.size();i++)names[i]=assets.get(i).getName();
        new AlertDialog.Builder(this).setTitle("اختر عنصرًا").setItems(names,(a,which)->{selected=assets.get(which);placed.add(new Placed(rel(selected),2,2));world.invalidate();note("أضيف العنصر إلى الخريطة. اسحبه لتغيير مكانه.");}).setNegativeButton("إغلاق",null).show();
    }
    void duplicate(){if(placed.isEmpty())return;Placed p=placed.get(placed.size()-1);placed.add(new Placed(p.path,p.x+1,p.y+1));world.invalidate();note("تم تكرار آخر عنصر.");}
    void deleteSelected(){if(!placed.isEmpty()){placed.remove(placed.size()-1);world.invalidate();note("تم حذف آخر عنصر من الخريطة.");}}
    void saveWorld(){
        try{JSONObject obj=new JSONObject();obj.put("name","عالمي");JSONArray arr=new JSONArray();
            for(Placed p:placed){JSONObject o=new JSONObject();o.put("asset",p.path);o.put("x",p.x);o.put("y",p.y);o.put("w",p.w);o.put("h",p.h);arr.put(o);}
            obj.put("objects",arr);File f=new File(projectDir,"world.json");FileOutputStream out=new FileOutputStream(f);out.write(obj.toString(2).getBytes("UTF-8"));out.close();note("تم حفظ العالم محليًا.");
        }catch(Exception e){note("فشل الحفظ: "+e.getMessage());}
    }
    void exportZip(){
        try{saveWorld();File out=new File(getExternalFilesDir(null),"MyWorld.zip");ZipOutputStream z=new ZipOutputStream(new FileOutputStream(out));zipDir(projectDir,projectDir,z);z.close();note("تم تصدير العالم: "+out.getAbsolutePath());}
        catch(Exception e){note("فشل التصدير: "+e.getMessage());}
    }
    void zipDir(File base,File f,ZipOutputStream z)throws Exception{
        File[] fs=f.listFiles();if(fs==null)return;byte[] buf=new byte[8192];
        for(File x:fs){if(x.isDirectory())zipDir(base,x,z);else{String name=base.toURI().relativize(x.toURI()).getPath();z.putNextEntry(new ZipEntry(name));FileInputStream in=new FileInputStream(x);int n;while((n=in.read(buf))>0)z.write(buf,0,n);in.close();z.closeEntry();}}
    }
    class WorldView extends View{
        Paint p=new Paint(3); float downX,downY; int moving=-1;
        WorldView(Context c){super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        protected void onDraw(Canvas c){
            super.onDraw(c);c.drawColor(Color.rgb(33,48,43));
            p.setColor(Color.rgb(53,75,62));for(int x=0;x<getWidth();x+=cell)for(int y=0;y<getHeight();y+=cell)c.drawRect(x,y,x+cell-1,y+cell-1,p);
            p.setColor(Color.argb(90,180,220,190));p.setStyle(Paint.Style.STROKE);
            for(int x=0;x<getWidth();x+=cell)c.drawLine(x,0,x,getHeight(),p);for(int y=0;y<getHeight();y+=cell)c.drawLine(0,y,getWidth(),y,p);p.setStyle(Paint.Style.FILL);
            for(int i=0;i<placed.size();i++){Placed a=placed.get(i);File f=new File(projectDir,a.path);Bitmap b=BitmapFactory.decodeFile(f.getAbsolutePath());float x=a.x*cell,y=a.y*cell;
                if(b!=null){c.drawBitmap(b,null,new RectF(x,y,x+cell,y+cell),p);b.recycle();}
                else{p.setColor(Color.YELLOW);c.drawRect(x+8,y+8,x+cell-8,y+cell-8,p);}
                if(i==placed.size()-1){p.setColor(Color.CYAN);p.setStyle(Paint.Style.STROKE);c.drawRect(x,y,x+cell,y+cell,p);p.setStyle(Paint.Style.FILL);}
            }
        }
        public boolean onTouchEvent(android.view.MotionEvent e){
            float x=e.getX(),y=e.getY();
            if(e.getAction()==MotionEvent.ACTION_DOWN){downX=x;downY=y;moving=placed.size()-1;return true;}
            if(e.getAction()==MotionEvent.ACTION_UP&&moving>=0){Placed a=placed.get(moving);a.x=Math.max(0,(int)(x/cell));a.y=Math.max(0,(int)(y/cell));invalidate();note("تم نقل العنصر إلى موقع جديد.");return true;}
            return true;
        }
    }
}

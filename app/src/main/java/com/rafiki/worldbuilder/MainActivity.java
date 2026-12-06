package com.rafiki.worldbuilder;

import android.app.*;
import android.os.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.*;
import android.view.ScaleGestureDetector;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    private static final int REQ_ZIP=10, REQ_IMAGE=11, REQ_EXPORT=12;
    private static final int MAX_ZIP_ENTRIES=3000;
    private static final long MAX_ZIP_BYTES=200L*1024L*1024L;
    private static final long MAX_ENTRY_BYTES=32L*1024L*1024L;
    private LinearLayout root, toolbar;
    private WorldView world;
    private TextView status, projectLabel;
    private final ArrayList<File> assets=new ArrayList<>();
    private final ArrayList<Placed> placed=new ArrayList<>();
    private final HashMap<String,Bitmap> bitmapCache=new HashMap<>();
    private final ArrayDeque<String> undoStack=new ArrayDeque<>(), redoStack=new ArrayDeque<>();
    private File projectDir;
    private String projectName="عالمي";
    private String selectedPath=null;
    private int selectedIndex=-1;
    private int cell=64;
    private boolean showGrid=true;
    private boolean snapToGrid=true;
    private int worldColor=Color.rgb(27,39,37);
    private boolean dirty=false;

    private static class Placed {
        String path;
        float x,y,w=1f,h=1f;
        boolean visible=true;
        Placed(String p,float x,float y){this.path=p;this.x=x;this.y=y;}
        Placed copy(){Placed p=new Placed(path,x,y);p.w=w;p.h=h;p.visible=visible;return p;}
    }

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(10,17,24));
        getWindow().setNavigationBarColor(Color.rgb(10,17,24));
        projectDir=new File(getFilesDir(),"world_builder_project");
        if(!projectDir.exists()) projectDir.mkdirs();
        scanAssets();
        loadWorld();
        buildUi();
    }

    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private TextView makeButton(String label,Runnable action){
        TextView b=new TextView(this);
        b.setText(label); b.setTextColor(Color.WHITE); b.setTextSize(13);
        b.setGravity(Gravity.CENTER); b.setPadding(dp(13),dp(11),dp(13),dp(11));
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(Color.rgb(22,49,61)); bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1),Color.rgb(55,142,158)); b.setBackground(bg);
        b.setOnClickListener(v->action.run());
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);
        lp.setMargins(dp(3),dp(3),dp(3),dp(3)); b.setLayoutParams(lp);
        return b;
    }

    private void buildUi(){
        root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(Color.rgb(13,20,27));
        LinearLayout header=new LinearLayout(this); header.setOrientation(1); header.setPadding(dp(12),dp(8),dp(12),dp(4));
        TextView title=new TextView(this); title.setText("رفيقي | صانع العوالم"); title.setTextColor(Color.WHITE); title.setTextSize(20); title.setGravity(Gravity.CENTER);
        header.addView(title,new LinearLayout.LayoutParams(-1,-2));
        projectLabel=new TextView(this); projectLabel.setText("المشروع: "+projectName); projectLabel.setTextColor(Color.rgb(102,240,255)); projectLabel.setTextSize(12); projectLabel.setGravity(Gravity.CENTER);
        header.addView(projectLabel,new LinearLayout.LayoutParams(-1,-2));
        root.addView(header);
        HorizontalScrollView scroller=new HorizontalScrollView(this); scroller.setHorizontalScrollBarEnabled(false);
        toolbar=new LinearLayout(this); toolbar.setOrientation(0);
        toolbar.addView(makeButton("استيراد ZIP",()->pickZip()));
        toolbar.addView(makeButton("إضافة صورة",()->pickImage()));
        toolbar.addView(makeButton("العناصر",()->showAssets()));
        toolbar.addView(makeButton("الطبقات",()->showLayers()));
        toolbar.addView(makeButton("محاذاة",()->toggleSnap()));
        toolbar.addView(makeButton("مسح العالم",()->clearWorld()));
        toolbar.addView(makeButton("تقطيع Sprite",()->sliceSpriteSheet()));
        toolbar.addView(makeButton("الخلفية",()->cycleBackground()));
        toolbar.addView(makeButton("تكرار",()->duplicateSelected()));
        toolbar.addView(makeButton("للأمام",()->moveLayer(1)));
        toolbar.addView(makeButton("للخلف",()->moveLayer(-1)));
        toolbar.addView(makeButton("تكبير العنصر",()->resizeSelected(1.2f)));
        toolbar.addView(makeButton("تصغير العنصر",()->resizeSelected(0.83f)));
        toolbar.addView(makeButton("إظهار/إخفاء",()->toggleSelectedVisibility()));
        toolbar.addView(makeButton("حذف",()->deleteSelected()));
        toolbar.addView(makeButton("تراجع",()->undo()));
        toolbar.addView(makeButton("إعادة",()->redo()));
        toolbar.addView(makeButton("شبكة",()->toggleGrid()));
        toolbar.addView(makeButton("حفظ",()->saveWorld()));
        toolbar.addView(makeButton("تصدير ZIP",()->exportZip()));
        toolbar.addView(makeButton("اسم العالم",()->renameWorld()));
        scroller.addView(toolbar); root.addView(scroller);
        world=new WorldView(this); root.addView(world,new LinearLayout.LayoutParams(-1,0,1));
        status=new TextView(this); status.setTextColor(Color.rgb(102,240,255)); status.setTextSize(12);
        status.setPadding(dp(10),dp(8),dp(10),dp(8)); status.setText("استورد حزمة صور، ثم افتح «العناصر» واختر ما تريد وضعه.");
        root.addView(status);
        setContentView(root);
    }

    private void note(String s){if(status!=null)status.setText(s);}
    private void updateProjectLabel(){if(projectLabel!=null)projectLabel.setText("المشروع: "+projectName+(dirty?" • غير محفوظ":""));}
    private void pickZip(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("application/zip");
        i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,REQ_ZIP);
    }
    private void pickImage(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,REQ_IMAGE);
    }
    private String displayName(Uri uri){
        Cursor c=null;
        try{c=getContentResolver().query(uri,null,null,null,null);if(c!=null&&c.moveToFirst()){
            int k=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(k>=0)return c.getString(k);
        }}catch(Exception ignored){}finally{if(c!=null)c.close();}
        return "asset_"+System.currentTimeMillis()+".png";
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        try{
            if(request==REQ_ZIP){
                try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
                int count=importZip(uri); scanAssets(); loadWorld(); showAssets();
                note("اكتمل الاستيراد: "+count+" ملفًا. اختر عنصرًا من قائمة العناصر.");
            }else if(request==REQ_IMAGE){
                String ext=extension(displayName(uri)); if(!isImageExt(ext))ext=".img";
                File f=copyUri(uri,"image_"+System.currentTimeMillis()+ext);
                scanAssets(); addAssetToWorld(f);
            }else if(request==REQ_EXPORT){
                saveWorldToDisk();
                OutputStream out=getContentResolver().openOutputStream(uri);
                if(out==null)throw new IOException("لم أستطع فتح مكان الحفظ");
                ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(out));
                zipDirectory(projectDir,projectDir,zip); zip.finish(); zip.close();
                note("تم تصدير العالم بنجاح إلى المكان الذي اخترته.");
            }
        }catch(Exception e){note("حدثت مشكلة: "+safeMessage(e));}
    }
    private String safeMessage(Exception e){String m=e.getMessage();return m==null?"خطأ غير معروف":m;}
    private String extension(String name){int i=name.lastIndexOf('.');return i>=0?name.substring(i).toLowerCase(Locale.US):"";}
    private boolean isImageExt(String e){return e.equals(".png")||e.equals(".jpg")||e.equals(".jpeg")||e.equals(".webp");}
    private File copyUri(Uri uri,String name)throws Exception{
        File out=new File(projectDir,name);
        InputStream in=getContentResolver().openInputStream(uri);
        if(in==null)throw new IOException("تعذر قراءة الملف");
        FileOutputStream os=new FileOutputStream(out);
        byte[] buf=new byte[8192];int n;
        try{while((n=in.read(buf))!=-1)os.write(buf,0,n);}finally{in.close();os.close();}
        return out;
    }

    private int importZip(Uri uri)throws Exception{
        InputStream raw=getContentResolver().openInputStream(uri);
        if(raw==null)throw new IOException("تعذر فتح ZIP");
        ZipInputStream zin=new ZipInputStream(new BufferedInputStream(raw));
        byte[] buf=new byte[8192]; int count=0, entries=0; long total=0;
        try{
            ZipEntry entry;
            while((entry=zin.getNextEntry())!=null){
                if(++entries>MAX_ZIP_ENTRIES)throw new IOException("الحزمة تحتوي ملفات كثيرة جدًا");
                String name=entry.getName().replace('\\','/');
                if(entry.isDirectory()){zin.closeEntry();continue;}
                if(name.startsWith("/")||name.contains("../")||name.equals("..")||name.startsWith("..\\")){
                    zin.closeEntry();continue;
                }
                String ext=extension(name);
                if(!(isImageExt(ext)||ext.equals(".json")||ext.equals(".tmx")||ext.equals(".ase")||ext.equals(".aseprite"))){
                    zin.closeEntry();continue;
                }
                File target=new File(projectDir,name);
                String base=projectDir.getCanonicalPath()+File.separator;
                if(!target.getCanonicalPath().startsWith(base)){zin.closeEntry();continue;}
                File parent=target.getParentFile();if(parent!=null&&!parent.exists())parent.mkdirs();
                FileOutputStream os=new FileOutputStream(target);long entryBytes=0;int n;
                try{
                    while((n=zin.read(buf))!=-1){
                        entryBytes+=n;total+=n;
                        if(entryBytes>MAX_ENTRY_BYTES||total>MAX_ZIP_BYTES)throw new IOException("حجم ZIP أكبر من الحد الآمن");
                        os.write(buf,0,n);
                    }
                }finally{os.close();}
                count++;
                zin.closeEntry();
            }
        }finally{zin.close();}
        clearBitmapCache(); return count;
    }

    private void scanAssets(){assets.clear();scanDirectory(projectDir);}
    private void scanDirectory(File dir){
        File[] files=dir.listFiles();if(files==null)return;
        for(File f:files){if(f.isDirectory())scanDirectory(f);else if(isImageExt(extension(f.getName())))assets.add(f);}
        Collections.sort(assets,(a,b)->a.getName().compareToIgnoreCase(b.getName()));
    }
    private String relative(File f){return projectDir.toURI().relativize(f.toURI()).getPath();}
    private File assetFile(String path){try{
        File f=new File(projectDir,path);if(!f.getCanonicalPath().startsWith(projectDir.getCanonicalPath()+File.separator))return null;return f;
    }catch(Exception e){return null;}}
    private void addAssetToWorld(File file){
        pushUndo(); Placed p=new Placed(relative(file),2,2);
        float visibleW=world==null?8:Math.max(1,world.getWidth()/(cell*world.zoom));
        float visibleH=world==null?8:Math.max(1,world.getHeight()/(cell*world.zoom));
        p.x=Math.max(0,visibleW/2);p.y=Math.max(0,visibleH/2);
        placed.add(p);selectedIndex=placed.size()-1;selectedPath=p.path;changed();
        note("أضيف العنصر. المسه واسحبه لتغيير مكانه، أو كبّر بإصبعين.");
    }
    private void showAssets(){
        scanAssets();
        if(assets.isEmpty()){note("لا توجد صور بعد. استورد ZIP أو أضف صورة.");return;}
        String[] names=new String[assets.size()];
        for(int i=0;i<assets.size();i++)names[i]=assets.get(i).getName();
        new AlertDialog.Builder(this).setTitle("اختر عنصرًا من الصور")
            .setItems(names,(dialog,which)->addAssetToWorld(assets.get(which)))
            .setPositiveButton("إغلاق",null).show();
    }
    private void moveLayer(int direction){
        if(!validSelection()){note("اختر عنصرًا أولًا.");return;}
        int target=selectedIndex+direction;if(target<0||target>=placed.size()){note("وصل العنصر إلى حد الطبقات.");return;}
        pushUndo();Collections.swap(placed,selectedIndex,target);selectedIndex=target;changed();
        note(direction>0?"تم تقديم العنصر للأمام.":"تم إرسال العنصر للخلف.");
    }
    private void resizeSelected(float factor){
        if(!validSelection()){note("اختر عنصرًا أولًا.");return;}
        pushUndo();Placed p=placed.get(selectedIndex);p.w=Math.max(0.25f,Math.min(8f,p.w*factor));p.h=Math.max(0.25f,Math.min(8f,p.h*factor));
        changed();note("تم تغيير حجم العنصر.");
    }
    private void toggleSelectedVisibility(){
        if(!validSelection()){note("اختر عنصرًا أولًا.");return;}
        pushUndo();Placed p=placed.get(selectedIndex);p.visible=!p.visible;changed();
        note(p.visible?"العنصر ظاهر الآن.":"تم إخفاء العنصر.");
    }
    private void duplicateSelected(){
        if(!validSelection()){note("اختر عنصرًا أولًا.");return;}
        pushUndo();Placed old=placed.get(selectedIndex);Placed p=old.copy();p.x+=0.7f;p.y+=0.7f;
        placed.add(p);selectedIndex=placed.size()-1;selectedPath=p.path;changed();note("تم تكرار العنصر المحدد.");
    }
    private boolean validSelection(){return selectedIndex>=0&&selectedIndex<placed.size();}
    private void deleteSelected(){
        if(!validSelection()){note("اختر عنصرًا أولًا.");return;}
        pushUndo();placed.remove(selectedIndex);selectedIndex=placed.isEmpty()?-1:Math.min(selectedIndex,placed.size()-1);
        selectedPath=selectedIndex<0?null:placed.get(selectedIndex).path;changed();note("تم حذف العنصر المحدد.");
    }
    private void toggleGrid(){showGrid=!showGrid;if(world!=null)world.invalidate();note(showGrid?"تم إظهار الشبكة.":"تم إخفاء الشبكة.");}
    private void toggleSnap(){snapToGrid=!snapToGrid;note(snapToGrid?"تم تفعيل محاذاة العناصر إلى الشبكة.":"تم إيقاف محاذاة الشبكة.");}
    private void showLayers(){
        if(placed.isEmpty()){note("لا توجد عناصر في العالم بعد.");return;}
        String[] names=new String[placed.size()];
        for(int i=0;i<placed.size();i++){Placed p=placed.get(placed.size()-1-i);File f=assetFile(p.path);
            names[i]=(p.visible?"● ":"○ ")+(f==null?p.path:f.getName());}
        new AlertDialog.Builder(this).setTitle("الطبقات — اضغط لاختيار عنصر")
            .setItems(names,(d,which)->{selectedIndex=placed.size()-1-which;selectedPath=placed.get(selectedIndex).path;
                world.invalidate();note("تم تحديد الطبقة: "+names[which]);})
            .setNegativeButton("إغلاق",null).show();
    }
    private void clearWorld(){
        if(placed.isEmpty()){note("العالم فارغ بالفعل.");return;}
        new AlertDialog.Builder(this).setTitle("مسح العالم")
            .setMessage("هل تريد إزالة جميع العناصر الموضوعة؟ لن تُحذف الصور المستوردة.")
            .setPositiveButton("مسح",(d,w)->{pushUndo();placed.clear();selectedIndex=-1;selectedPath=null;changed();note("تم مسح العناصر. الصور الأصلية ما زالت محفوظة.");})
            .setNegativeButton("إلغاء",null).show();
    }
    private void cycleBackground(){
        if(worldColor==Color.rgb(27,39,37))worldColor=Color.rgb(46,57,76);
        else if(worldColor==Color.rgb(46,57,76))worldColor=Color.rgb(91,73,48);
        else worldColor=Color.rgb(27,39,37);
        changed();note("تم تغيير لون خلفية مساحة العمل.");
    }
    private void sliceSpriteSheet(){
        scanAssets();if(assets.isEmpty()){note("أضف صورة ورقة الإطارات أولًا.");return;}
        String[] names=new String[assets.size()];for(int i=0;i<assets.size();i++)names[i]=assets.get(i).getName();
        new AlertDialog.Builder(this).setTitle("اختر ورقة الإطارات")
            .setItems(names,(d,which)->showSliceOptions(assets.get(which))).setNegativeButton("إلغاء",null).show();
    }
    private void showSliceOptions(File sheet){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(18),dp(8),dp(18),0);
        EditText rows=new EditText(this);rows.setHint("عدد الصفوف");rows.setInputType(2);rows.setText("1");
        EditText cols=new EditText(this);cols.setHint("عدد الأعمدة");cols.setInputType(2);cols.setText("4");
        panel.addView(rows);panel.addView(cols);
        new AlertDialog.Builder(this).setTitle("تقطيع ورقة الإطارات").setMessage("سيتم حفظ كل إطار كصورة منفصلة.")
            .setView(panel).setPositiveButton("تقطيع",(d,w)->{
                try{int r=Integer.parseInt(rows.getText().toString()),c=Integer.parseInt(cols.getText().toString());
                    sliceImage(sheet,r,c);
                }catch(Exception e){note("أدخل عدد صفوف وأعمدة صحيحًا.");}
            }).setNegativeButton("إلغاء",null).show();
    }
    private void sliceImage(File sheet,int rows,int cols)throws Exception{
        if(rows<1||cols<1||rows>256||cols>256||(long)rows*(long)cols>256L)throw new IOException("الحد الأقصى 256 إطارًا");
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(sheet.getAbsolutePath(),bounds);
        if(bounds.outWidth<=0||bounds.outHeight<=0)throw new IOException("الصورة غير صالحة");
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;
        while(bounds.outWidth/opts.inSampleSize>2048||bounds.outHeight/opts.inSampleSize>2048)opts.inSampleSize*=2;
        opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap source=BitmapFactory.decodeFile(sheet.getAbsolutePath(),opts);
        if(source==null)throw new IOException("تعذر قراءة ورقة الإطارات");
        int fw=source.getWidth()/cols,fh=source.getHeight()/rows;
        if(fw<1||fh<1){source.recycle();throw new IOException("عدد الصفوف أو الأعمدة أكبر من الصورة");}
        File folder=new File(projectDir,"sprites/"+sheet.getName().replaceAll("\\.[^.]+$",""));
        if(!folder.exists())folder.mkdirs();
        int index=0;
        try{
            for(int y=0;y<rows;y++)for(int x=0;x<cols;x++){
                int width=(x==cols-1)?source.getWidth()-x*fw:fw;
                int height=(y==rows-1)?source.getHeight()-y*fh:fh;
                Bitmap frame=Bitmap.createBitmap(source,x*fw,y*fh,width,height);
                File out=new File(folder,String.format(Locale.US,"frame_%03d.png",index++));
                FileOutputStream stream=new FileOutputStream(out);
                try{frame.compress(Bitmap.CompressFormat.PNG,100,stream);}finally{stream.close();if(frame!=source)frame.recycle();}
            }
        }finally{source.recycle();}
        scanAssets();note("تم تقطيع ورقة الإطارات إلى "+index+" صورة منفصلة.");
    }
    private void renameWorld(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setText(projectName);
        new AlertDialog.Builder(this).setTitle("اسم العالم").setView(input)
            .setPositiveButton("حفظ الاسم",(d,w)->{String n=input.getText().toString().trim();if(!n.isEmpty()){projectName=n;dirty=true;updateProjectLabel();note("تم تغيير اسم العالم.");}})
            .setNegativeButton("إلغاء",null).show();
    }

    private JSONArray serializeObjects(){
        JSONArray arr=new JSONArray();
        for(Placed p:placed){JSONObject o=new JSONObject();try{
            o.put("asset",p.path);o.put("x",p.x);o.put("y",p.y);o.put("w",p.w);o.put("h",p.h);o.put("visible",p.visible);arr.put(o);
        }catch(Exception ignored){}}
        return arr;
    }
    private JSONObject serializeWorld()throws Exception{
        JSONObject obj=new JSONObject();obj.put("format","rafiki-world");obj.put("version",2);
        obj.put("name",projectName);obj.put("grid",showGrid);obj.put("snap",snapToGrid);obj.put("background",worldColor);obj.put("objects",serializeObjects());return obj;
    }
    private void saveWorld(){
        try{saveWorldToDisk();dirty=false;updateProjectLabel();note("تم حفظ العالم على الهاتف.");}
        catch(Exception e){note("فشل الحفظ: "+safeMessage(e));}
    }
    private void saveWorldToDisk()throws Exception{
        File f=new File(projectDir,"world.json");FileOutputStream out=new FileOutputStream(f);
        try{out.write(serializeWorld().toString(2).getBytes("UTF-8"));}finally{out.close();}
    }
    private void loadWorld(){
        File f=new File(projectDir,"world.json");if(!f.exists())return;
        placed.clear();selectedIndex=-1;selectedPath=null;
        try{
            byte[] data=new byte[(int)Math.min(f.length(),2*1024*1024)];FileInputStream in=new FileInputStream(f);
            int off=0,n;while(off<data.length&&(n=in.read(data,off,data.length-off))>0)off+=n;in.close();
            JSONObject obj=new JSONObject(new String(data,0,off,"UTF-8"));
            projectName=obj.optString("name","عالمي");showGrid=obj.optBoolean("grid",true);snapToGrid=obj.optBoolean("snap",true);worldColor=obj.optInt("background",Color.rgb(27,39,37));
            JSONArray arr=obj.optJSONArray("objects");if(arr!=null)for(int i=0;i<arr.length();i++){
                JSONObject o=arr.optJSONObject(i);if(o==null)continue;String path=o.optString("asset","");
                if(assetFile(path)==null)continue;Placed p=new Placed(path,(float)o.optDouble("x",0),(float)o.optDouble("y",0));
                p.w=(float)o.optDouble("w",1);p.h=(float)o.optDouble("h",1);p.visible=o.optBoolean("visible",true);placed.add(p);
            }
        }catch(Exception ignored){placed.clear();}
    }
    private void changed(){dirty=true;updateProjectLabel();if(world!=null)world.invalidate();}
    private String snapshot(){try{return serializeWorld().toString();}catch(Exception e){return "{}";}}
    private void pushUndo(){
        undoStack.push(snapshot());while(undoStack.size()>40)undoStack.removeLast();redoStack.clear();
    }
    private void restoreSnapshot(String value){
        try{
            JSONObject obj=new JSONObject(value);projectName=obj.optString("name","عالمي");showGrid=obj.optBoolean("grid",true);snapToGrid=obj.optBoolean("snap",true);worldColor=obj.optInt("background",Color.rgb(27,39,37));
            placed.clear();JSONArray a=obj.optJSONArray("objects");
            if(a!=null)for(int i=0;i<a.length();i++){JSONObject o=a.getJSONObject(i);String path=o.optString("asset","");
                if(assetFile(path)==null)continue;Placed p=new Placed(path,(float)o.optDouble("x",0),(float)o.optDouble("y",0));
                p.w=(float)o.optDouble("w",1);p.h=(float)o.optDouble("h",1);p.visible=o.optBoolean("visible",true);placed.add(p);}
            selectedIndex=placed.isEmpty()?-1:placed.size()-1;selectedPath=selectedIndex<0?null:placed.get(selectedIndex).path;
            changed();
        }catch(Exception ignored){}
    }
    private void undo(){
        if(undoStack.isEmpty()){note("لا توجد خطوة للتراجع عنها.");return;}
        redoStack.push(snapshot());restoreSnapshot(undoStack.pop());note("تم التراجع عن آخر تعديل.");
    }
    private void redo(){
        if(redoStack.isEmpty()){note("لا توجد خطوة لإعادتها.");return;}
        undoStack.push(snapshot());restoreSnapshot(redoStack.pop());note("تمت إعادة التعديل.");
    }
    private void exportZip(){
        try{saveWorldToDisk();Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE,safeFileName(projectName)+".zip");startActivityForResult(i,REQ_EXPORT);
        }catch(Exception e){note("تعذر تجهيز التصدير: "+safeMessage(e));}
    }
    private String safeFileName(String s){return s.replaceAll("[\\\\/:*?\"<>|]","_").trim();}
    private void zipDirectory(File base,File dir,ZipOutputStream zip)throws Exception{
        File[] files=dir.listFiles();if(files==null)return;byte[] buf=new byte[8192];
        for(File f:files){
            if(f.isDirectory())zipDirectory(base,f,zip);
            else{
                String name=base.toURI().relativize(f.toURI()).getPath();
                zip.putNextEntry(new ZipEntry(name));FileInputStream in=new FileInputStream(f);
                try{int n;while((n=in.read(buf))!=-1)zip.write(buf,0,n);}finally{in.close();}
                zip.closeEntry();
            }
        }
    }
    private Bitmap getBitmap(String path){
        Bitmap cached=bitmapCache.get(path);if(cached!=null&&!cached.isRecycled())return cached;
        File f=assetFile(path);if(f==null||!f.exists())return null;
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(f.getAbsolutePath(),bounds);
        if(bounds.outWidth<=0||bounds.outHeight<=0)return null;
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;
        while(bounds.outWidth/opts.inSampleSize>512||bounds.outHeight/opts.inSampleSize>512)opts.inSampleSize*=2;
        opts.inPreferredConfig=Bitmap.Config.RGB_565;
        Bitmap b=BitmapFactory.decodeFile(f.getAbsolutePath(),opts);
        if(b!=null){if(bitmapCache.size()>12)clearBitmapCache();bitmapCache.put(path,b);}return b;
    }
    private void clearBitmapCache(){for(Bitmap b:bitmapCache.values())if(b!=null&&!b.isRecycled())b.recycle();bitmapCache.clear();}

    @Override protected void onPause(){
        super.onPause();
        try{saveWorldToDisk();}catch(Exception ignored){}
    }
    @Override protected void onDestroy(){super.onDestroy();clearBitmapCache();}

    private class WorldView extends View{
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final ScaleGestureDetector scaleDetector;
        float zoom=1f, cameraX=0,cameraY=0;
        float lastX,lastY,startX,startY;
        boolean draggingObject=false,panning=false;
        int movingIndex=-1;
        WorldView(Context c){super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);
            scaleDetector=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
                @Override public boolean onScale(ScaleGestureDetector detector){
                    float old=zoom;zoom=Math.max(0.35f,Math.min(3.5f,zoom*detector.getScaleFactor()));
                    float focusX=detector.getFocusX(),focusY=detector.getFocusY();
                    cameraX=focusX-(focusX-cameraX)*(zoom/old);cameraY=focusY-(focusY-cameraY)*(zoom/old);
                    invalidate();return true;
                }
            });
        }
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);canvas.drawColor(worldColor);
            canvas.save();canvas.translate(cameraX,cameraY);canvas.scale(zoom,zoom);
            float step=cell;float left=-cameraX/zoom,top=-cameraY/zoom;
            float right=(getWidth()-cameraX)/zoom,bottom=(getHeight()-cameraY)/zoom;
            if(showGrid){
                paint.setColor(Color.rgb(55,76,66));paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1f);
                float sx=(float)Math.floor(left/step)*step,sy=(float)Math.floor(top/step)*step;
                for(float x=sx;x<right;x+=step)canvas.drawLine(x,top,x,bottom,paint);
                for(float y=sy;y<bottom;y+=step)canvas.drawLine(left,y,right,y,paint);
            }
            paint.setStyle(Paint.Style.FILL);
            for(int i=0;i<placed.size();i++){
                Placed item=placed.get(i);if(!item.visible)continue;
                float x=item.x*cell,y=item.y*cell,w=item.w*cell,h=item.h*cell;
                Bitmap b=getBitmap(item.path);
                if(b!=null)canvas.drawBitmap(b,null,new RectF(x,y,x+w,y+h),paint);
                else{paint.setColor(Color.DKGRAY);canvas.drawRect(x,y,x+w,y+h,paint);}
                if(i==selectedIndex){
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.5f);
                    paint.setColor(Color.rgb(102,240,255));canvas.drawRect(x,y,x+w,y+h,paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            canvas.restore();
            paint.setColor(Color.WHITE);paint.setTextSize(dp(11));canvas.drawText("تكبير: "+Math.round(zoom*100)+"%",dp(8),getHeight()-dp(10),paint);
        }
        private int hit(float sx,float sy){
            float wx=(sx-cameraX)/(cell*zoom),wy=(sy-cameraY)/(cell*zoom);
            for(int i=placed.size()-1;i>=0;i--){Placed p=placed.get(i);
                if(p.visible&&wx>=p.x&&wx<=p.x+p.w&&wy>=p.y&&wy<=p.y+p.h)return i;
            }return -1;
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            scaleDetector.onTouchEvent(event);
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                lastX=event.getX();lastY=event.getY();startX=lastX;startY=lastY;
                movingIndex=hit(lastX,lastY);draggingObject=movingIndex>=0;panning=!draggingObject;
                if(draggingObject){pushUndo();selectedIndex=movingIndex;selectedPath=placed.get(movingIndex).path;invalidate();}
                return true;
            }
            if(action==MotionEvent.ACTION_POINTER_DOWN){panning=false;draggingObject=false;return true;}
            if(action==MotionEvent.ACTION_MOVE){
                if(event.getPointerCount()>1)return true;
                float x=event.getX(),y=event.getY(),dx=x-lastX,dy=y-lastY;
                if(draggingObject&&movingIndex>=0&&movingIndex<placed.size()){
                    Placed p=placed.get(movingIndex);p.x=Math.max(0,p.x+dx/(cell*zoom));p.y=Math.max(0,p.y+dy/(cell*zoom));
                    dirty=true;updateProjectLabel();
                }else if(panning){cameraX+=dx;cameraY+=dy;}
                lastX=x;lastY=y;invalidate();return true;
            }
            if(action==MotionEvent.ACTION_UP){
                if(draggingObject&&movingIndex>=0){
                    if(snapToGrid&&movingIndex<placed.size()){Placed p=placed.get(movingIndex);p.x=Math.max(0,Math.round(p.x));p.y=Math.max(0,Math.round(p.y));}
                    invalidate();note("تم تحديد العنصر وتحريكه. اضغط حفظ للاحتفاظ بالتغييرات.");
                }
                else if(panning&&Math.abs(event.getX()-startX)<dp(8)&&Math.abs(event.getY()-startY)<dp(8)){
                    selectedIndex=-1;selectedPath=null;invalidate();
                }
                draggingObject=false;panning=false;movingIndex=-1;return true;
            }
            if(action==MotionEvent.ACTION_CANCEL){draggingObject=false;panning=false;movingIndex=-1;return true;}
            return true;
        }
    }
}
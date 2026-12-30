package com.mod.bank;
import android.app.*; import android.content.Intent; import android.media.MediaPlayer;
import android.net.Uri; import android.os.Bundle; import android.widget.*;
import java.io.*; import java.nio.*; import java.nio.channels.FileChannel; import java.util.*;

public class MainActivity extends Activity {
  static class S { File fsb; int index; String name; S(File f,int i,String n){fsb=f;index=i;name=n;} public String toString(){return name;} }
  ArrayList<S> list=new ArrayList<>(); ArrayAdapter<S> ad; TextView info; EditText start,end,vol;
  S sel; MediaPlayer mp; File out;

  public void onCreate(Bundle b){ super.onCreate(b);
    LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.setFitsSystemWindows(true); l.setPadding(24,24,24,24);
    button(l,"Buka file .bank",()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"); startActivityForResult(i,1);});
    info=new TextView(this); l.addView(info);
    ListView lv=new ListView(this); ad=new ArrayAdapter<>(this,android.R.layout.simple_list_item_activated_1,list);
    lv.setAdapter(ad); lv.setChoiceMode(1); lv.setOnItemClickListener((p,v,i,id)->{sel=list.get(i); info.setText("Dipilih: "+sel.name);});
    l.addView(lv,new LinearLayout.LayoutParams(-1,0,1));
    start=field(l,"Potong awal (detik)","0"); end=field(l,"Potong akhir (detik, 0 = sampai habis)","0"); vol=field(l,"Volume (%)","100");
    button(l,"Putar hasil edit",()->render(this::play));
    button(l,"Stop",this::stop);
    button(l,"Simpan WAV",()->render(()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("audio/wav")
      .putExtra(Intent.EXTRA_TITLE,sel.name.replaceAll("[^\\w.-]","_")+".wav"),2)));
    setContentView(l);
  }
  void button(LinearLayout l,String t,Runnable r){ Button b=new Button(this); b.setText(t); b.setOnClickListener(v->r.run()); l.addView(b); }
  EditText field(LinearLayout l,String label,String val){ TextView t=new TextView(this); t.setText(label); l.addView(t);
    EditText e=new EditText(this); e.setText(val); e.setInputType(8194); l.addView(e); return e; }
  interface Job{ void run() throws Exception; }
  void bg(Job j){ info.setText("Memproses..."); new Thread(()->{ try{j.run();}catch(Exception e){msg("Gagal: "+e.getMessage());} }).start(); }
  void msg(String s){ runOnUiThread(()->info.setText(s)); }

  protected void onActivityResult(int req,int res,Intent d){
    if(res!=RESULT_OK||d==null)return; Uri u=d.getData();
    if(req==1){ stop(); list.clear(); sel=null; ad.notifyDataSetChanged(); bg(()->load(u)); }
    else bg(()->{ try(InputStream in=new FileInputStream(out); OutputStream o=getContentResolver().openOutputStream(u)){copy(in,o);} msg("WAV tersimpan"); });
  }
  static void copy(InputStream in,OutputStream o) throws IOException{ byte[] b=new byte[65536]; int n; while((n=in.read(b))>0)o.write(b,0,n); }

  void load(Uri u) throws Exception{
    for(File f:getCacheDir().listFiles())f.delete();
    File bank=new File(getCacheDir(),"in.bank");
    try(InputStream in=getContentResolver().openInputStream(u); OutputStream o=new FileOutputStream(bank)){copy(in,o);}
    ArrayList<S> found=new ArrayList<>(); int k=0;
    try(RandomAccessFile r=new RandomAccessFile(bank,"r")){
      MappedByteBuffer m=r.getChannel().map(FileChannel.MapMode.READ_ONLY,0,r.length()); m.order(ByteOrder.LITTLE_ENDIAN);
      for(int p=0;p+64<m.limit();p++){
        if(m.getInt(p)!=0x35425346)continue; // "FSB5"
        int ver=m.getInt(p+4), n=m.getInt(p+8), sh=m.getInt(p+12), nt=m.getInt(p+16), data=m.getInt(p+20);
        int head=ver==0?64:60; long size=(long)head+sh+nt+(data&0xffffffffL);
        if(ver<0||ver>1||n<=0||sh<0||nt<0||p+size>m.limit())continue;
        File f=new File(getCacheDir(),(k++)+".fsb");
        ByteBuffer part=m.duplicate(); part.position(p); part.limit((int)(p+size));
        try(FileChannel c=new FileOutputStream(f).getChannel()){while(part.hasRemaining())c.write(part);}
        int names=p+head+sh;
        for(int i=0;i<n;i++){ String name="sample_"+(i+1);
          if(nt>0){ int q=names+m.getInt(names+i*4); ByteArrayOutputStream s=new ByteArrayOutputStream(); byte c; while((c=m.get(q++))!=0)s.write(c); name=s.toString("UTF-8"); }
          found.add(new S(f,i+1,name)); }
        p+=(int)size-1;
      }
    }
    bank.delete();
    runOnUiThread(()->{ list.addAll(found); ad.notifyDataSetChanged(); info.setText(found.isEmpty()?"Tidak ada FSB5 (bank terenkripsi atau bank tanpa sample)":found.size()+" sample ditemukan"); });
  }

  static double num(EditText e){ try{return Double.parseDouble(e.getText().toString());}catch(Exception x){return 0;} }
  void render(Job after){
    if(sel==null){msg("Pilih sample dulu");return;}
    stop(); S s=sel; double a=num(start), z=num(end), g=num(vol)/100;
    bg(()->{
      File raw=new File(getCacheDir(),"raw.wav"); raw.delete();
      Process p=new ProcessBuilder(getApplicationInfo().nativeLibraryDir+"/libvgm.so","-i","-s",""+s.index,"-o",raw.getPath(),s.fsb.getPath()).redirectErrorStream(true).start();
      copy(p.getInputStream(),new ByteArrayOutputStream());
      if(p.waitFor()!=0||!raw.exists())throw new IOException("format sample tidak bisa di-decode");
      out=new File(getCacheDir(),"edit.wav"); trim(raw,out,a,z,g);
      msg("Siap: "+s.name); runOnUiThread(()->{try{after.run();}catch(Exception e){msg(e.toString());}});
    });
  }
  // WAV PCM16 -> potong + volume
  static void trim(File in,File to,double a,double z,double g) throws IOException{
    try(RandomAccessFile r=new RandomAccessFile(in,"r"); OutputStream o=new BufferedOutputStream(new FileOutputStream(to))){
      int ch=1,rate=44100; long len=0; r.seek(12);
      while(r.getFilePointer()+8<=r.length()){
        int id=r.readInt(), n=Integer.reverseBytes(r.readInt()); long next=r.getFilePointer()+n+(n&1);
        if(id==0x64617461){len=n;break;}
        if(id==0x666d7420){ r.readShort(); ch=Short.reverseBytes(r.readShort()); rate=Integer.reverseBytes(r.readInt()); }
        r.seek(next);
      }
      int fr=ch*2; long total=len/fr, from=Math.min(total,Math.max(0,(long)(a*rate))), end=z>0?Math.min(total,(long)(z*rate)):total;
      int bytes=(int)(Math.max(0,end-from)*fr); if(bytes==0)throw new IOException("rentang potong kosong");
      ByteBuffer h=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
      h.put("RIFF".getBytes()).putInt(36+bytes).put("WAVEfmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)ch)
       .putInt(rate).putInt(rate*fr).putShort((short)fr).putShort((short)16).put("data".getBytes()).putInt(bytes); o.write(h.array());
      r.seek(r.getFilePointer()+from*fr); byte[] buf=new byte[65536];
      while(bytes>0){ int n=Math.min(bytes,buf.length); r.readFully(buf,0,n);
        ShortBuffer sb=ByteBuffer.wrap(buf,0,n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        for(int i=0;i<sb.limit();i++)sb.put(i,(short)Math.max(-32768,Math.min(32767,sb.get(i)*g)));
        o.write(buf,0,n); bytes-=n; }
    }
  }
  void play() throws Exception{ stop(); mp=new MediaPlayer(); mp.setDataSource(out.getPath()); mp.prepare(); mp.start(); }
  void stop(){ if(mp!=null){mp.release(); mp=null;} }
  protected void onDestroy(){ stop(); super.onDestroy(); }
}

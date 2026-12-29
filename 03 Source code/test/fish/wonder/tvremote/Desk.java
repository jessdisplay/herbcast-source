package fish.wonder.tvremote;
import java.io.*; import java.nio.file.*; import java.util.*;
public class Desk implements Platform {
  static final String[][] A={{"com.netflix.ninja","Netflix","1"},{"com.disney.disneyplus","Disney+","1"},{"com.amazon.amazonvideo.livingroom","Prime Video","1"},{"com.google.android.youtube.tv","YouTube","1"},{"au.com.kayosports.tv","Kayo Sports","1"},{"au.com.streamotion.ares.tv","Binge","1"},{"au.com.stan.and","Stan","1"},{"au.net.abc.iview","ABC iview","1"},{"com.sbs.ondemand.tv","SBS On Demand","1"},{"com.swm.live","7plus",""},{"au.com.mi9.jumpin.app","9Now","1"},{"com.android.vending","Google Play Store","1"},{"com.apple.atve.androidtv.appletv","Apple TV","1"},{"com.wbd.stream","HBO Max","1"},{"com.tcl.browser","Browser",""},{"fish.wonder.tvremote","Herbcast",""}};
  File d; Desk(File d){this.d=d;d.mkdirs();}
  public File dir(){return d;}
  public List<App> apps(){List<App> l=new ArrayList<>();for(String[] a:A)l.add(new App(a[0],a[1],!a[2].isEmpty()));return l;}
  public byte[] banner(String id){try{return Files.readAllBytes(Paths.get("/home/claude/tvapp/test/banners/"+id+".png"));}catch(IOException e){return null;}}
  public String label(String id){for(String[] a:A)if(a[0].equals(id))return a[1];return "";}
  public boolean isHome(String id){return id.contains("launcher");}
  public String door(String id){return id+"/.Main";} public String apk(){return "/data/app/x/base.apk";} public double level(){return .3;} public boolean muted(){return false;}
  public byte[] asset(String n)throws IOException{return Files.readAllBytes(Paths.get((System.getenv("CHK")!=null&&n.equals("channels.json")?"/home/claude/test/chk.json":"/home/claude/tvapp/assets/"+n)));}
  public byte[] shrink(byte[] b,int w){return b;}
  public String channel(){try{return new String(Files.readAllBytes(Paths.get("/tmp/playing"))).trim();}catch(IOException e){return "";}}
  public void wake(){System.out.println("wake");}
  public boolean press(long k){return k==24||k==25||k==164;} public boolean awake(){return !new File("/tmp/asleep").exists();}
  public int version(){return Integer.parseInt(System.getenv().getOrDefault("APPV","10"));}
  public String about(){return "Desk";} public File store(){return dir();}
  volatile Screen sc; static final File OK=new File("/home/claude/test/tv/mirror");
  public boolean mirroring(){return OK.exists();}
  public void mirror(Screen s){System.out.println("mirror "+(s!=null));sc=s;if(s==null)return;final Screen me=s;new Thread(){public void run(){try{for(int i=0;sc==me;i=(i+1)%40){me.frame(Files.readAllBytes(Paths.get("/home/claude/tvapp/test/frames/"+i+".jpg")));Thread.sleep(85);}}catch(Exception e){System.out.println(e);}}}.start();}
  public void log(String s,Throwable t){System.out.println(s+" "+t);}
  public static void main(String[] a)throws Exception{
    if(a.length>1&&a[0].equals("key")){StringBuilder b=new StringBuilder();for(String l:Files.readAllLines(Paths.get(a[1])))if(!l.startsWith("-"))b.append(l);System.out.println(new Identity(Base64.getDecoder().decode(b.toString())).adbKey());return;}
    Updater.news="http://localhost:8398/latest.json";Updater.files="http://localhost:8398/";Updater.gap=1;
    if(System.getenv("ADBPORT")!=null)Adb.port=Integer.parseInt(System.getenv("ADBPORT"));
    if(a.length>1){boolean[][] m=Qr.encode(a[1]);for(boolean[] r:m){StringBuilder b=new StringBuilder();for(boolean x:r)b.append(x?1:0);System.out.println(b);}return;}
    if(System.getenv("CHK")!=null){Checker.pause=300;Checker.soon=4000;Checker.calm=20;}if(System.getenv("CALM")!=null)Checker.calm=Long.parseLong(System.getenv("CALM"));if(!System.getenv().getOrDefault("DAY","").isEmpty()){Playlists.day=Long.parseLong(System.getenv("DAY"));Playlists.nap=500;}if(System.getenv("YT")!=null){Channels.site=System.getenv("YT");Channels.page=System.getenv("YT")+"w/";}Feed.api="http://localhost:8399";Feed.art="http://localhost:8399/";Feed.pause=5;
    if(System.getenv("GUIDE")!=null){Guide.shelf=System.getenv("GUIDE");Recorder.room=1<<20;Recorder.tick=500;}
    Web.start(new Desk(new File(a[0])));Thread.sleep(Long.MAX_VALUE);}
}

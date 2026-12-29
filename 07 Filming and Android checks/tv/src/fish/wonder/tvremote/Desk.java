package fish.wonder.tvremote;
import java.io.*;import java.nio.file.*;import java.util.*;import java.awt.*;import java.awt.image.BufferedImage;import javax.imageio.ImageIO;
public class Desk implements Platform{
 static String[] A={"com.netflix.ninja|Netflix","com.disney.disneyplus|Disney+","fish.wonder.tvremote|Herbcast","com.amazon.amazonvideo.livingroom|Prime Video","com.google.android.youtube.tv|YouTube","au.com.kayosports.tv|Kayo Sports","au.com.streamotion.ares.tv|Binge","au.com.stan.and|Stan","com.apple.atve.androidtv.appletv|Apple TV","com.wbd.stream|HBO Max","au.net.abc.iview|ABC iview"};
 public File dir(){return new File("d");}
 public java.util.List<App> apps(){java.util.List<App> l=new ArrayList<>();for(String a:A){String[] p=a.split("\\|");l.add(new App(p[0],p[1],new File("b/"+p[0]+".png").exists()));}return l;}
 public byte[] banner(String id){try{return Files.readAllBytes(Paths.get("b/"+id+".png"));}catch(IOException e){return null;}}
 public String label(String id){for(String a:A)if(a.startsWith(id+"|"))return a.split("\\|")[1];return "";}
 public boolean isHome(String id){return id.contains("launcher");}
 public String door(String id){return id+"/.Main";} public int version(){return 21;} public String apk(){return "/x/base.apk";} public boolean press(long k){return false;}
 public double level(){return .3;} public boolean muted(){return false;} public boolean awake(){return !new File("/tmp/asleep").exists();} public String about(){return "Desk";} public File store(){return dir();}
 public byte[] asset(String n)throws IOException{return Files.readAllBytes(Paths.get("x/assets/"+n));}
 public String channel(){try{return new String(Files.readAllBytes(Paths.get("/tmp/playing"))).trim();}catch(IOException e){return "";}}
 public byte[] shrink(byte[] b,int w){try{BufferedImage i=ImageIO.read(new ByteArrayInputStream(b));if(i==null)return null;if(i.getWidth()<w)w=i.getWidth();int h=i.getHeight()*w/i.getWidth();BufferedImage o=new BufferedImage(w,h,1);Graphics2D g=o.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);g.drawImage(i,0,0,w,h,null);ByteArrayOutputStream s=new ByteArrayOutputStream();ImageIO.write(o,"jpg",s);return s.toByteArray();}catch(Exception e){return null;}}
 public void wake(){} public boolean mirroring(){return false;} public void mirror(Screen s){} public void log(String s,Throwable t){System.out.println(s+" "+t);}
 public static void main(String[] a)throws Exception{Adb.port=5599;Updater.news="http://127.0.0.1:1/";Web.start(new Desk());Thread.sleep(Long.MAX_VALUE);}
}

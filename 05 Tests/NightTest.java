package fish.wonder.tvremote;
import java.io.File;
public class NightTest{
 static long w,u,r;static File d;static Night n;
 static void go(long min,boolean on,boolean net){for(int i=0;i<min*3;i++){w+=20000;u+=20000;r+=20000;n.look(w,u,r,on,net);}}
 static void fresh(){d=new File("/tmp/nt/"+System.nanoTime());d.mkdirs();w=1798462800000L;u=r=9000000;n=new Night(d);go(5,true,true);}
 public static void main(String[] a){java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Australia/Brisbane"));
  fresh();go(480,false,true);go(2,true,true);System.out.println("reachable : "+Night.text());
  fresh();go(30,false,true);w+=26000000;u+=26000000;r+=300;n.look(w,u,r,true,true);System.out.println("deep, woken by button: "+Night.text());
  fresh();go(30,false,true);for(int i=0;i<4;i++){w+=6000000;u+=6000000;go(1,false,false);}go(1,true,true);System.out.println("deep in parts: "+Night.text());
  fresh();go(30,false,true);w+=20000000;u=40000;r=40000;n=new Night(d);n.look(w,u,r,true,true);System.out.println("restart: "+Night.text());
  fresh();go(60,false,true);go(90,false,false);go(1,true,true);System.out.println("wifi: "+Night.text());
  String b=Night.text();go(3,false,true);go(1,true,true);System.out.println("3 min off ignored: "+b.equals(Night.text()));
  fresh();go(60,false,true);n=new Night(d);go(60,false,true);n=new Night(d);go(1,true,true);System.out.println("app restarted twice: "+Night.text());
  n=new Night(d);System.out.println("kept: "+!Night.text().isEmpty());
 }}

package fish.wonder.tvremote;
import android.app.*;import android.content.*;import android.view.*;import org.junit.*;import org.junit.runner.*;import org.robolectric.*;import org.robolectric.android.controller.*;import org.robolectric.annotation.*;import org.robolectric.shadows.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=33) @LooperMode(LooperMode.Mode.PAUSED)
public class StartTest{
 static void p(String s){System.out.println("STEP "+s);}
 void spin(int n)throws Exception{for(int i=0;i<n;i++){Thread.sleep(100);ShadowLooper.idleMainLooper(100,java.util.concurrent.TimeUnit.MILLISECONDS);}}
 @Test public void start()throws Exception{ShadowLog.stream=System.out;Adb.port=5599;Updater.news="http://127.0.0.1:1/";Application app=RuntimeEnvironment.getApplication();
  Thread.setDefaultUncaughtExceptionHandler((t,e)->{System.out.println("CRASH in "+t.getName());e.printStackTrace(System.out);});
  new BootReceiver().onReceive(app,new Intent(Intent.ACTION_MY_PACKAGE_REPLACED));p("after update starts "+((ShadowApplication)org.robolectric.shadow.api.Shadow.extract(app)).getNextStartedService());
  ServiceController<RemoteService> s=Robolectric.buildService(RemoteService.class).create().startCommand(0,1);p("service up");
  ActivityController<MainActivity> m=Robolectric.buildActivity(MainActivity.class).create().start().resume().visible();p("main up, phase "+RemoteService.phase()+" trouble '"+RemoteService.trouble()+"'");
  spin(100);p("phase "+RemoteService.phase()+" trouble '"+RemoteService.trouble()+"' finishing "+m.get().isFinishing());Intent n=((ShadowActivity)org.robolectric.shadow.api.Shadow.extract(m.get())).getNextStartedActivity();p("goes on to "+n);
  m.pause().stop().destroy();
  ActivityController<ScreenActivity> c=Robolectric.buildActivity(ScreenActivity.class).create().start().resume().visible();spin(5);p("screen up");
  for(int k:new int[]{19,20,21,22,23,4})for(int a:new int[]{0,1})c.get().dispatchKeyEvent(new KeyEvent(a,k));spin(30);p("keys ok, finishing "+c.get().isFinishing());c.pause().stop().destroy();
  ActivityController<MainActivity> z=Robolectric.buildActivity(MainActivity.class,new Intent(app,MainActivity.class).putExtra("quiet",true)).create();p("quiet start: closes itself "+z.get().isFinishing()+", starts "+((ShadowApplication)org.robolectric.shadow.api.Shadow.extract(app)).getNextStartedService());z.destroy();
  ActivityController<MainActivity> q=Robolectric.buildActivity(MainActivity.class,new Intent(app,MainActivity.class).putExtra("stay",true)).create().start().resume().visible();spin(40);p("code page stays "+!q.get().isFinishing());q.pause().stop().destroy();
  ActivityController<PlayerActivity> y=Robolectric.buildActivity(PlayerActivity.class,new Intent(app,PlayerActivity.class).putExtra("channel","docplus").putExtra("back",true)).create().start().resume().visible();spin(20);y.get().onBackPressed();p("player back goes to "+((ShadowActivity)org.robolectric.shadow.api.Shadow.extract(y.get())).getNextStartedActivity());y.pause().stop().destroy();
  spin(250);p("night text '"+Night.text()+"' file "+new java.io.File(new AndroidPlatform(app).dir(),"night.txt").exists());p("end");}
}

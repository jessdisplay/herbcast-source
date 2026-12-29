package fish.wonder.tvremote;
import java.util.*;
public class KeepAliveTest{
  static StringBuilder l;static boolean up,wired;static boolean fixJoin,fixPower;
  static KeepAlive.Radio r=new KeepAlive.Radio(){public boolean wired(){return wired;}public boolean reaches(){return up;}public void rejoin(){l.append("J");if(fixJoin)up=true;}public void power(boolean on){l.append(on?"1":"0");if(on&&fixPower)up=true;}};
  static String run(boolean start,boolean w,boolean j,boolean p,int n)throws Exception{l=new StringBuilder();wired=w;fixJoin=j;fixPower=p;KeepAlive k=new KeepAlive(new Desk(new java.io.File("/tmp/ka")){public void log(String s,Throwable t){}},r);up=start;k.check(1);up=false;for(int i=0;i<n;i++){l.append(".");k.check(1);}return l+(up?" up":" down");}
  public static void main(String[] a)throws Exception{
    System.out.println("rejoin fixes it:   "+run(true,false,true,false,6));
    System.out.println("restart fixes it:  "+run(true,false,false,true,8));
    System.out.println("router is off:     "+run(true,false,false,false,60));
    System.out.println("on a cable:        "+run(true,true,false,false,12));
    System.out.println("router never answers: "+run(false,false,false,false,12));}}

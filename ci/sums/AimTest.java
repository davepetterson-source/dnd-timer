package com.catstorm.staralign;
public class AimTest {
  static int n; static void eq(double a,double b,double t,String s){n++; if(Math.abs(a-b)>t) throw new RuntimeException(s+" "+a+" vs "+b);}
  public static void main(String[] q){
    for(int h=0;h<360;h+=7) for(int a=-80;a<=80;a+=5) for(int r=-40;r<=40;r+=10){
      double H=Math.toRadians(h),A=Math.toRadians(a),Q=Math.toRadians(r);
      double[] y={Math.sin(H)*Math.cos(A),Math.cos(H)*Math.cos(A),Math.sin(A)}, x0={Math.cos(H),-Math.sin(H),0};
      double[] z0={x0[1]*y[2]-x0[2]*y[1],x0[2]*y[0]-x0[0]*y[2],x0[0]*y[1]-x0[1]*y[0]}, x=new double[3],z=new double[3];
      for(int i=0;i<3;i++){x[i]=x0[i]*Math.cos(Q)+z0[i]*Math.sin(Q); z[i]=z0[i]*Math.cos(Q)-x0[i]*Math.sin(Q);}
      float[] R=new float[9]; for(int i=0;i<3;i++){R[3*i]=(float)x[i];R[3*i+1]=(float)y[i];R[3*i+2]=(float)z[i];}
      eq(Aim.turn(Aim.bearing(R),h),0,.01,"bearing"); 
      eq(Aim.tilt(y[2]*9.81,x[2]*9.81,y[2]*9.81,z[2]*9.81),a,.001,"alt");
    }
    eq(Aim.turn(5,0),-5,0,"left"); eq(Aim.turn(355,0),5,0,"right"); eq(Aim.turn(0,180),-180,0,"half");
    eq(Aim.dialAngle(54,54),0,0,"dial at bubble"); eq(Aim.dialAngle(60,54),14.4,1e-9,"higher marks right"); eq(Aim.dialAngle(0,10),-24,1e-9,"lower marks left");
    eq(Aim.ownError(1.5+.6,-1.5+.6),.6,1e-9,"zero"); eq(Aim.whole(359.7),0,0,"whole");
    if(!Aim.compassPoint(359).equals("N")||!Aim.compassPoint(184.6).equals("S")||!Aim.compassPoint(45).equals("NE")) throw new RuntimeException("points");
    System.out.println(n+" sums right");
  }}

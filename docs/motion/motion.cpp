#include <cmath>
#include <cstdio>
#include <algorithm>
#include <cstdint>
#include <cstdlib>
#include <array>
#include <vector>
using namespace std;
constexpr int W=720,H=1280,N=W*H;
constexpr float pi=M_PI, tau=2*pi;
struct Vec {
 float x=0,y=0,z=0;
 Vec operator+(Vec b)const{return{x+b.x,y+b.y,z+b.z};}
 Vec operator-(Vec b)const{return{x-b.x,y-b.y,z-b.z};}
 Vec operator*(float f)const{return{x*f,y*f,z*f};}
 Vec operator*(Vec b)const{return{x*b.x,y*b.y,z*b.z};}
 void operator+=(Vec b){x+=b.x;y+=b.y;z+=b.z;}
};
Vec mix(Vec a,Vec b,float t){return a+(b-a)*t;}
float mix(float a,float b,float t){return a+(b-a)*t;}
float sat(float f){return clamp(f,0.f,1.f);}
float smooth(float a,float b,float f){f=sat((f-a)/(b-a));return f*f*(3-2*f);}
float sq(float x){return x*x;}
float cube(float x){return x*x*x;}
float gauss(float x){return expf(-x*x);}
float rand01(uint32_t v){v^=v>>16;v*=0x7feb352d;v^=v>>15;v*=0x846ca68b;v^=v>>16;return (v>>8)/16777216.f;}
float noise(float x){int n=floorf(x);return mix(rand01(n),rand01(n+1),smooth(0,1,x-n));}
Vec img[N], work[N];
uint8_t rgb[N*3];
void splat(float x,float y,float r,Vec color) {
 if(x<-r||x>=W+r||y<-r||y>=H+r)return;
 float k=1/(r*r);
 for(int j=max(0,(int)(y-r));j<=min(H-1,(int)(y+r));++j)
  for(int i=max(0,(int)(x-r));i<=min(W-1,(int)(x+r));++i){
   float l=sat(1-(sq(x-i)+sq(y-j))*k);
   img[j*W+i]+=color*(l*l);
  }
}
void blur(const Vec* src,Vec* dest,int radius,int stride,int len,int lineCount,int delta) {
 for(int l=0;l<lineCount;++l){
  int b=l*delta; Vec val{};
  for (int j=-radius;j<=radius;++j)val+=src[b+max(0,j)*stride];
  for (int i=0;i<len;++i) {
   dest[b+i*stride]=val*(1.f/(radius*2+1));
   val+=src[b+min(i+radius+1,len-1)*stride]-src[b+max(i-radius,0)*stride];
  }
 }
}
void bloom(int radius,float strength){
 static Vec layer[N];
 blur(img,work,radius,1,W,H,W);
 blur(work,layer,radius,W,H,W,1);
 blur(layer,work,radius,1,W,H,W);
 blur(work,layer,radius,W,H,W,1);
 for(int i=0;i<N;++i)img[i]+=layer[i]*strength;
}
uint8_t mapColor(float f,float dither){
 return (uint8_t)clamp(255.f*sqrtf(max(0.f,1.f-expf(-f)))+dither,0.f,255.f);
}
void render(bool linear){
 for(int i=0;i<N;++i) {
  Vec c=img[i];
  float g=(rand01(i)-.5f)*2;
  if(linear){
   rgb[i*3]=mapColor(c.x,g);rgb[i*3+1]=mapColor(c.y,g);rgb[i*3+2]=mapColor(c.z,g);
  }else{
   rgb[i*3]=clamp(c.x+g,0.f,255.f);rgb[i*3+1]=clamp(c.y+g,0.f,255.f);rgb[i*3+2]=clamp(c.z+g,0.f,255.f);
  }
 }
 fwrite(rgb,1,N*3,stdout);
}
void rot(float&x,float&y,float t){float c=cosf(t),s=sinf(t),a=x*c-y*s;y=x*s+y*c;x=a;}
void stars(float t){
 for(int i=0;i<1300;++i){
  int j=i*7;
  float x=W*rand01(j)+14*cosf(t+j),y=H*rand01(j+1)+23*sinf(t+j/2.f);
  float depth=rand01(j+2),size=1.2f+depth*.85f+powf(depth,40)*4;
  Vec c=mix({.04f,.75f,1.1f},{.7f,.08f,.4f},rand01(j+3));
  float lum=(.2f+.1f*sinf(rand01(j+4)*tau+2*t))*(.12f+rand01(j+5))/(size*size);
  splat(x,y,size,c*lum); if(rand01(j+4)<.08f)splat(x,y,size*7,c*(lum*.07f));
 }
}
void knot(float t){
 fill(img,img+N,Vec{.0005f,.0015f,.006f});
 stars(t);
 const Vec warm={1.2f,.032f,.04f},ice={.0015f,.48f,1.f},violet={.31f,.031f,.75f},peach={1.f,.31f,.035f};
 for(int n=0;n<190;n++){
  float u=rand01(n+11),v=(u-.5f)*2;
  float twist=tau*rand01(n+240),depth=rand01(n+550),power=.008f+.056f*powf(rand01(n+901),4);
  float fiber=(n%7==0?.88f:.05f)+rand01(n+74)*.3f;
  for(int m=0;m<1600;m++){
   int seed=n*1600+m;
   float a=tau*(m+rand01(seed+15)*.96f)/1600.f;
   float b=3*a+t+v*.57f+.055f*sinf(8*a+twist+t);
   float h=cosf(b);
   float radius=165+91*h+v*29+fiber*22*sinf(twist+2*a+t)+fiber*8*(rand01(seed)-.5f);
   float dir=2*a-.32f*sinf(t)+.23f*v;
   float x=radius*cosf(dir),y=radius*sinf(dir),z=123*sinf(b)+36*cosf(3*a+twist-t);
   rot(y,z,.56f+.28f*sinf(t));rot(x,z,.3f*cosf(t));rot(x,y,-.4f+.2f*sinf(t));
   float perspective=1/(1-z*.00155f);
   x*=perspective;y*=perspective;
   float blend=.5f+.5f*sinf(2*a+v*.9f-t);
   Vec c=mix(mix(ice,violet,sq(u)*.58f),mix(warm,peach,depth*.65f),smooth(.33f,.65f,blend));
   float heat=smooth(.85f,1.f,cosf(5*a+t*2+v*3));
   float p=power*perspective*perspective*(.58f+heat*2.1f)*(.22f+1.8f*rand01(seed+122));
   float size=(1.38f+rand01(seed+885)*.83f)*perspective;
   if(rand01(seed+661)>.996f){size*=1.7f;p*=8;}
   splat(W*.5f+x,H*.465f+y*1.3f,size,c*p);
  }
 }
 bloom(5,.65f);bloom(25,.7f);bloom(74,.3f);
}
void fields(float t){
 fill(img,img+N,Vec{.0008f,.0023f,.0012f});stars(t*.999999f);
 for(int layer=0;layer<3;layer++){
  for(int i=0;i<340;i++){
   float u=i/340.f,v=u*2-1;
   float h=rand01(i*3+layer);
   float strength=.025f+.11f*powf(h,3)+.27f*powf(1-u,14);
   for(int a=0;a<1455;a++){
    float x=(a-6)*.5f, k=x/W;
    float s=k*tau*.75f+layer*3;
    float y=370+layer*230+v*113+95*sinf(s+t+2.3f*u)+65*sinf(1.2f*s-t-3*u)+42*cosf(s*1.7f+t*2+v*1.8f);
    y+=v*42*sinf(2.6f*s-t)-.62f*(x-W*.5f);
    float z=sinf(s*1.4f+t+u*2+layer);
    float f=.5f+.5f*sinf(s+u*3+t);
    Vec color=mix({.001f,.59f,.56f},{.56f,1.f,.008f},smooth(.25f,.96f,f));
    float intensity=strength*(.15f+.65f*sq(.5f+.5f*z));
    float falloff=1.2f+(.5f-.5f*z)*1.5f;
    if(i%7==0 && (a+int(45*sinf(t+h*6)))%31==0) {falloff*=1.25f;intensity*=11;}
    splat(x,y,falloff,color*intensity);
   }
  }
 }
 bloom(4,.43f);bloom(18,.4f);bloom(80,.2f);
}
#include "sunset.cpp"
int main(int argc,char** argv){
 if(argc!=5) return 1;
 int id=atoi(argv[1]),first=atoi(argv[2]),end=atoi(argv[3]),frames=atoi(argv[4]);
 if(id<0||id>2||first<0||first>=end||end>frames) return 1;
 for(int n=first;n<end;++n){
  float t=n*tau/frames;
  if(id==0)knot(t);else if(id==1)sunset(t);else fields(t);
  render(id!=1);
 }
}

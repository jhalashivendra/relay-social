float noise2(float x,float y){
 int m=floorf(y);
 return mix(noise(x+m*331),noise(x+(m+1)*331),smooth(m,m+1,y));
}
float hill(float x,float seed,float roughness){
 float h=0,sz=155;
 for(int k=0;k<9;k++){h+=(noise(x/sz+seed*17+11*k)-.5f)*sz*roughness;sz*=.51f;}
 return h;
}
void mark(float x,float y,float r,Vec c,float a){
 for(int j=max(0,(int)(y-r-1));j<=min(H-1,(int)(y+r+1));++j)
  for(int i=max(0,(int)(x-r-1));i<=min(W-1,(int)(x+r+1));++i){
   float l=smooth(r+.6f,r-.6f,sqrtf(sq(i-x)+sq(j-y)));
   Vec &target=img[j*W+i];target=mix(target,c,a*l);
  }
}
void sunset(float t){
 int level=730;
 float sx=328+4*sinf(t),sy=498+11*cosf(t),srad=93;
 float xt=15*sinf(t);
 for(int y=0;y<level;++y){
  float v=float(y)/level;
  Vec sky=mix({32,33,84},{230,84,105},smooth(-.05f,.71f,v));
  sky=mix(sky,{255,183,100},smooth(.44f,.88f,v));
  float CT=cosf(t)*.29f;
  for(int x=0;x<W;++x){
   float rad=sqrtf(sq(x-sx)+sq(y-sy));
   Vec c=sky+Vec{83,52,15}*gauss(rad/300);
   c+=Vec{32,42,14}*gauss((rad-srad)/42);
   c=mix(c,{255,246,193},smooth(srad+1,srad-1,rad));
   float X=x+.57f*y+xt,Y=y-22*noise(x/340.f+y/100.f);
   float cloud=noise2(X/270,Y/32+CT)*.55f+noise2(X/122,Y/11+CT)*.3f+.15f*noise2(X/48,Y/4+CT);
   c=mix(c,{255,159,109},smooth(.58f,.94f,cloud)*.39f);
   c+=Vec{35,15,9}*sq(sinf(v*pi));
   img[x+y*W]=c;
  }
 }
 for(int i=0;i<146;++i){
  float x=rand01(i)*W,y=rand01(i+1)*450.f;
  mark(x,y,.65f+rand01(i+30),{255,221,195},sq(1-y/450.f)*(.55f+.35f*sinf(t*2+i)));
 }
 // Receding valleys, atmospheric perspective, and pines silhouetted against mist.
 constexpr Vec colors[]={{240,130,100},{218,99,94},{173,77,96},{124,56,94},{69,41,80},{32,30,64},{18,22,49}};
 for(int layer=0;layer<7;layer++){
  int side=layer%2;
  for(int x=0;x<W;++x){
   float u=x+xt*layer*.14f;
   float middle=side?.61f:.36f;
   float ramp=side?.67f-u/W:u/W-.32f;
   float edge=layer*.08f;
   float top=591+32*layer-hill(u,layer+8,layer<3?.75f:.48f)
      -182*ramp-100*sq(ramp)+layer*2.4f;
   if(layer==0)top-=20;
   if(layer==1)top-=17;
   if(layer>=4){
    float tree=layer==4?4:layer==5?12:20;
    float p=fmodf(u+1000,tree*.45f)/(tree*.45f);
    top-=tree*(1-abs(p-.5f)*1.9f)*(.5f+noise(u*.105f)*1.2f)+rand01(x+layer)*2;
   }
   for(int y=max(0,(int)top);y<level;++y){
    float depth=smooth(top,top+105,y);
    float light=gauss((x-sx)/175)*gauss((y-sy)/155)*max(0.f,1-layer*.16f);
    Vec c=colors[layer]+Vec{65,34,10}*light+Vec{26,23,16}*depth;
    c+=Vec{18,8,6}*smooth(646,730,y);
    Vec &p=img[y*W+x];p=mix(p,c,sat(y-top+1));
   }
  }
 }
 // A flock glides through; changing wing angles follow a staggered flight rhythm.
 for(int k=0;k<13;k++){
  float u=t/tau+.37f+rand01(k+33)*.33f;
  float x=(u-floorf(u))*1000-150;
  float y=369+58*sinf(k*7.94f)+21*cosf(t+rand01(k)*3)+9*sinf(2*t+k);
  float scale=.48f+.62f*rand01(k+2);
  float beat=sinf((4+k%3)*t+k);
  Vec color={52,30,57};
  for(int b=-22;b<=22;++b){
   float dx=abs(b)*.5f;
   float dy=-dx*(.86f+.62f*beat)+sq(dx)*.068f;
   mark(x+b*.5f*scale,y+dy*scale,(1.4f-.1f*dx)*scale,color,.9f);
  }
 }
 for(int y=level;y<H;++y){
  float depth=(y-level)/550.f;
  float dt=.26f+depth*.85f;
  float flow=sinf(y*.78f+t*4)+.6f*cosf(y*.176f+t*2)+.38f*cosf(y*1.18f-t*5);
  for(int x=0;x<W;++x){
   float ripple=sinf(y*1.82f+.011f*x+t*5+flow)*cosf(y*.19f+x*.043f+t*2)
    +.57f*sinf(.38f*y+.009f*x+3*t+flow)+.53f*cosf(y*.66f+.015f*x+t*3);
   float ix=clamp(x+dt*ripple*17,0.f,W-1.f),iy=clamp(2*level-y+dt*(ripple*28+flow*19),0.f,level-1.f);
   Vec c=img[int(iy)*W+int(ix)];
   c=mix(c,{28,34,73},.31f+.53f*depth);
   c+=Vec{72,35,7}*gauss((x-sx)/(112+depth*150))*(1-depth);
   c+=Vec{18,13,10}*(ripple*dt);
   float beam=gauss((x-sx+ripple*57)/(53+depth*148))*sq(1-depth);
   c+=Vec{227,177,84}*(smooth(.21f,1.36f,ripple)*beam*1.7f);
   c+=Vec{245,163,33}*smooth(1.64f,1.9f,ripple)*gauss((x-sx)/170)*sq(1-depth);
   img[y*W+x]=c;
  }
 }
 for(int x=0;x<W;++x){
  float rise=340*sq(abs(x-W*.54f)/380.f);
  int bank=int(1270-rise+hill(x,41,.5f));
  for(int y=max(0,bank);y<H;++y)img[y*W+x]={14,16,42};
  if(rand01(x+744)>.72f){
   float h=(.13f+.55f*rand01(x))*rise;
   float d=4*sinf(t+x*.01f);
   for(int j=0;j<h;j++){
    float u=1-j/h;
    float bw=(h-j)*.137f*(.56f+.44f*rand01(j/2+x))+.6f;
    int center=x+int(d*sq(1-u));
    for(int q=max(0,int(center-bw));q<=min(W-1,int(center+bw));q++)img[(bank-j)*W+q]={14,16,42};
   }
  }
 }
 for(int i=0;i<119;++i){
  float x=rand01(i+443)*W+12*cosf(t+i),y=843+rand01(i+981)*460+18*sinf(t+i);
  float lum=sat(.55f+sinf(2*t+float(i)*1.37f));
  float r=1+rand01(i)*1.6f;
  splat(x,y,r*4,{20*lum,10*lum,4*lum});
  splat(x,y,r,{184*lum,108*lum,46*lum});
 }
}

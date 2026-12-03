void fx(){ vec2 l=L; float r=length(l), an=atan(l.y,l.x), k=uA.x; float d=an-uA.z; d=atan(sin(d),cos(d)); float u=d/uA.w;
  float en=fbm(vec2(r*7.+uA.y,u*1.5+uA.y*2.))-.5; float arc=1.-smoothstep(.42,1.12,abs(u)+en*.6);
  float rs=(.03+.95*(1.-pow(1.-k,2.4)))*.76; float fn=fbm(vec2(u*2.2+uA.y,k*3.+uA.y))-.5; float rf=rs*(1.+fn*.2-.05*u*u);
  float wdt=.024+.054*k; float x=(r-rf)/wdt; vec2 q=vec2(u*3.,r*9.-k*7.)+uA.y; float cl=fbm(q), cl2=fbm(q*2.3+cl*1.7);
  float front=exp(-x*x*(x>0.?1.1:.5))*(.3+1.25*cl2);
  float wake=exp(-max(rf-r,0.)/(.11+.23*k))*step(r,rf)*(.2+.95*cl)*smoothstep(0.,.1,r);
  float st=pow(fbm(vec2(u*4.+uA.y,r*3.-k*5.)),1.5)*wake*uB.z;
  float a=(front+wake*.4+st*.7)*pow(1.-k,1.3)*uB.y*arc; o=vec4(mix(uC.rgb,vec3(1.),clamp(front*.45,0.,1.))*a,1.); }

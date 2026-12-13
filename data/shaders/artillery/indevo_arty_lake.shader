uniform vec4 uP[9];
uniform vec4 uS[6];

vec3 ramp(float h){h=clamp(h,0.,1.4); vec3 c=mix(vec3(.16,.012,.008),vec3(.74,.10,.02),smoothstep(0.,.38,h)); c=mix(c,vec3(1.,.42,.06),smoothstep(.3,.68,h)); c=mix(c,vec3(1.,.80,.34),smoothstep(.62,1.,h)); c=mix(c,vec3(1.,.96,.82),smoothstep(1.05,1.35,h)); return c;}
float pool(vec2 w,vec4 p){ if(p.w<=0.01||p.z<=0.) return 0.; vec2 d=(w-p.xy)/(p.z*p.w); return exp(-dot(d,d)*1.6)*smoothstep(0.,.3,p.w); }

void fx(){ vec2 w=vW; float hE=uD.x, sE=uD.y, seed=uD.z, reach=uD.w, t=uT; vec2 wd=vec2(.86,.5);
  // noise free bound first, the cloud and the plume cost a dozen fbm per pixel
  float fb=0.; for(int i=0;i<9;i++) fb+=pool(w,vec4(uP[i].xy,uP[i].z*1.6,uP[i].w)); for(int j=0;j<6;j++) fb+=pool(w,vec4(uS[j].xy,uS[j].z*1.6,uS[j].w));
  float pb=0.; if(reach>.01&&uE.x>.01) for(int s=1;s<=6;s++){ float k=float(s)/6.; vec2 ws=w-wd*reach*k; float sp=(1.+.55*k)*2.2; for(int i=0;i<9;i++) pb+=pool(ws,vec4(uP[i].xy,uP[i].z*sp,uP[i].w)); }
  if(fb<.02&&pb*uE.x<.02) discard;
  float f=0.; for(int i=0;i<9;i++) f+=pool(w,uP[i]); for(int j=0;j<6;j++) f+=pool(w,uS[j]);
  vec2 p=w/620.+seed; vec2 wp=vec2(fbm(p*.6+t*.05),fbm(p*.6+5.2-t*.06)); vec2 q=p+1.5*wp; vec2 t1=t*vec2(.03,.015);
  float n1=fbm(q+t1), n1b=fbm(q+t1+vec2(.035)), n2=fbm(q*2.2-t*vec2(.045,-.02)+3.1), n3=fbm(q*4.5+t*vec2(-.06,.035)+8.3);
  float d=smoothstep(.1,.7,f+(n1-.5)*.55+(n3-.5)*.14); float cover=d*(.55+.55*n1+.25*n3); float c2=clamp(cover/.85,0.,1.); float a=pow(c2*c2*(3.-2.*c2),1.1)*.94*sE;
  float lit=clamp((n1-n1b)*9.,-1.,1.); float whorl=(1.-smoothstep(.02,.16,abs(n2-.5)))*smoothstep(.2,.6,d);
  vec2 fp=w/85.; float g2=fbm(fp*1.1+n1*2.4+vec2(t*.6,t*.16)+seed); float g3=fbm3(fp*2.6-vec2(0.,t*1.8)+g2*2.); float surge=.62+1.25*pow(fbm(w/240.+vec2(t*1.1,-t*.8)+seed*3.),1.6);
  float deep=smoothstep(.28,1.05,f+(n2-.5)*.6+(g3-.42)*.42*hE);
  float heat=deep*(.14+1.45*pow(g2,1.45)+.6*g3*g3)*surge*(1.-.5*whorl)*hE+(1.-deep)*d*.5*hE*smoothstep(.5,.72,g2)*g3;
  vec3 soot=vec3(.1,.06,.05), body=vec3(.38,.18,.1), light=vec3(.95,.48,.17);
  vec3 c=mix(soot,body,smoothstep(.2,.8,n1*.7+n3*.3)); c=mix(c,light,clamp(.08+lit*.4+deep*.3,0.,1.)*.6*(.25+.75*hE)); c*=1.-whorl*.3; c*=.8+.3*smoothstep(.2,1.,d);
  c=mix(vec3(dot(c,vec3(.34)))*vec3(1.05,.98,.92),c,.35+.65*hE);
  vec3 fc=ramp(heat);
  float pl=0.; vec2 sw=w+vec2(n1-.5,n2-.5)*150.;
  if(reach>.01) for(int s=1;s<=6;s++){ float k=float(s)/6.; vec2 ws=sw-wd*reach*k-vec2(-wd.y,wd.x)*(n1b-.5)*260.*k; float sp=1.+.55*k; float g=0.; for(int i=0;i<9;i++) g+=pool(ws,vec4(uP[i].xy,uP[i].z*sp,uP[i].w)); pl+=g*(1.-.6*k)*smoothstep(.1,.55,k); }
  vec2 sq2=w/330.-wd*t*.22+seed; float r1=fbm(sq2+vec2(fbm(sq2*.7+t*.04),fbm(sq2*.7+3.1))*1.3), r2=fbm(sq2*2.3-wd*t*.3+r1*2.);
  float bil=1.-abs(2.*r2-1.); float sm=smoothstep(.2,.85,pl*.62*(.4+1.2*r1)+(r2-.5)*.3)*uE.x; float puff=smoothstep(.3,.78,r2)*(.45+.55*r1);
  vec3 sc=mix(vec3(.03,.027,.028),vec3(.175,.145,.118),puff); sc+=vec3(.16,.125,.07)*pow(bil,5.)*.5; sc+=vec3(.9,.3,.05)*smoothstep(.12,.9,f+pl*.16)*hE*(.1+.5*puff);
  float sa=clamp(sm*(.8+.5*r2),0.,.96)*(1.-.75*deep*hE);
  vec3 cc=mix(c,fc,smoothstep(.1,.46,heat)); float oa=a+sa*(1.-a);
  vec3 add=fc*smoothstep(.72,1.25,heat)*clamp((heat-.7)*1.2,0.,1.)*.5*a*(1.-sa*.85);
  // premultiplied: the alpha blended cloud and the additive core in one pass
  o=vec4((cc*a*(1.-sa)+sc*sa+add)*uAlpha,oa); }

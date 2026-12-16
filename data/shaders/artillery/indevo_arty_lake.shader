uniform vec4 uP[9];
uniform vec4 uS[6];

vec3 ramp(float h){h=clamp(h,0.,1.4); vec3 c=mix(vec3(.16,.012,.008),vec3(.74,.10,.02),smoothstep(0.,.38,h)); c=mix(c,vec3(1.,.42,.06),smoothstep(.3,.68,h)); c=mix(c,vec3(1.,.80,.34),smoothstep(.62,1.,h)); c=mix(c,vec3(1.,.96,.82),smoothstep(1.05,1.35,h)); return c;}
float pool(vec2 w,vec4 p){ if(p.w<=0.01||p.z<=0.) return 0.; vec2 d=(w-p.xy)/(p.z*p.w); return exp(-dot(d,d)*1.6)*smoothstep(0.,.3,p.w); }

// fire field at S pool radii: its sum in g, the way out of the fire in gr
void wide(vec2 w,float S,out float g,out vec2 gr){ g=0.; gr=vec2(0.);
  for(int i=0;i<9;i++){ vec4 p=uP[i]; if(p.w>.01&&p.z>0.){ float R=p.z*p.w*S; vec2 dd=(w-p.xy)/R; float e=exp(-dot(dd,dd)*1.6)*smoothstep(0.,.3,p.w); g+=e; gr+=e*dd/R; } }
  for(int j=0;j<6;j++){ vec4 p=uS[j]; if(p.w>.01&&p.z>0.){ float R=p.z*1.2*S; vec2 dd=(w-p.xy)/R; float e=exp(-dot(dd,dd)*1.6)*p.w*.7; g+=e; gr+=e*dd/R; } } }

void fx(){ vec2 w=vW; float hE=uD.x, sE=uD.y, seed=uD.z, S=uD.w, t=uT, sg=uE.x;
  // noise free bound first, the cloud and the smoke cost a dozen fbm per pixel
  float fb=0.; for(int i=0;i<9;i++) fb+=pool(w,vec4(uP[i].xy,uP[i].z*1.6,uP[i].w)); for(int j=0;j<6;j++) fb+=pool(w,vec4(uS[j].xy,uS[j].z*1.6,uS[j].w));
  float g=0.; vec2 gr=vec2(0.); if(sg>.01) wide(w,S,g,gr);
  if(fb<.02&&g*sg<.012) discard;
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
  // smoke: 320 su noise rides out of the fire along gr at 40 su/s in two 8 s phases that cross fade, so it has no direction of its own
  // skipped under the dense cloud, where it would show through 8% at most
  vec3 sc=vec3(0.); float sa=0.;
  if(sg>.01&&a<.92){ vec2 u=gr/max(g,1e-6)*230.*S; vec2 n=u/max(length(u),.7);
    float ph=fract(t/8.), ph2=fract(t/8.+.5), k1=1.-abs(2.*ph-1.);
    vec2 wq=(w+(vec2(n1,n2)-.5)*170.)/320.+seed; vec2 x1=wq-n*(ph-.5), x2=wq-n*(ph2-.5)+7.3;
    float N=mix(fbm(x2),fbm(x1),k1); N=.5+(N-.5)/sqrt(k1*k1+(1.-k1)*(1.-k1));
    float D=mix(fbm3(x2*2.+N*1.2),fbm3(x1*2.+N*1.2),k1), Di=mix(fbm3((x2-n*.156)*2.+N*1.2),fbm3((x1-n*.156)*2.+N*1.2),k1);
    float dens=smoothstep(.1,.8,g*(.3+1.35*N)+(D-.5)*.34); float puff=smoothstep(.15,.85,D*.6+N*.4);
    // Di is the same noise 50 su nearer the fire: the side of a billow that faces the fire is lit
    float face=clamp(.5+(D-Di)*.4,0.,1.);
    sc=mix(vec3(.044,.045,.05),vec3(.18,.185,.2),puff)*(.55+.6*face)+vec3(.9,.34,.07)*hE*smoothstep(.02,.8,g)*.3*(.1+.62*face*face)*(.45+.55*puff);
    sa=clamp(dens*(.31+.21*D),0.,.96)*sg*(1.-smoothstep(.84,.92,a)); }
  // the smoke lies under the cloud; premultiplied: the alpha blended cloud and the additive core in one pass
  vec3 cc=mix(c,fc,smoothstep(.1,.46,heat)); float oa=a+sa*(1.-a);
  vec3 add=fc*smoothstep(.72,1.25,heat)*clamp((heat-.7)*1.2,0.,1.)*.5*a;
  o=vec4((cc*a+sc*sa*(1.-a)+add)*uAlpha,oa); }

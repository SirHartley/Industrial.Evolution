vec3 ramp(float h){h=clamp(h,0.,1.4); vec3 c=mix(vec3(.16,.012,.008),vec3(.74,.10,.02),smoothstep(0.,.38,h)); c=mix(c,vec3(1.,.42,.06),smoothstep(.3,.68,h)); c=mix(c,vec3(1.,.80,.34),smoothstep(.62,1.,h)); c=mix(c,vec3(1.,.96,.82),smoothstep(1.05,1.35,h)); return c;}
void fx(){ vec2 l=L; float env=uA.y, seed=uA.z, gain=uA.w; float r=length(l); vec2 p=l*uB.x;
  float n=fbm(rot(uT*.13)*p+seed); float n2=fbm(rot(-uT*.21)*p*2.1+seed*1.7+n*2.1+vec2(uT*.35,0.)); float n3=fbm3(p*4.5-vec2(0.,uT*.9)+n2*2.);
  float edge=r+(n-.5)*.7; float cov=1.-smoothstep(.5,.88,edge); float heat=cov*(.1+1.25*pow(n2,1.6)+.35*n3*n3)*(1.15-.5*r);
  heat*=env*gain; vec3 c=ramp(heat);
  float a=clamp(cov*(.55+heat*1.6),0.,1.)*min(env*1.6,1.), ad=clamp((heat-.7)*1.2,0.,1.)*.55*env;
  // premultiplied: the alpha blended body and the additive core in one pass
  o=vec4((c*a+c*smoothstep(.72,1.25,heat)*ad)*uAlpha,a); }

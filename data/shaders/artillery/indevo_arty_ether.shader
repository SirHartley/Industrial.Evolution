void fx(){ vec2 d=L*uB.x; float r=length(d), k=uA.x, ts=k*uB.z;
  float R=uB.y*(.4+.6*(1.-pow(1.-clamp(ts/.5,0.,1.),3.)))*(1.+.22*k); float q=r/R;
  float ang=uB.w*(ts+.7)/(q*1.25+.42); vec2 sp=rot(ang)*(d/uB.y);
  vec2 wq=vec2(fbm(sp*1.4+uA.y+vec2(0.,ts*.08)),fbm(sp*1.4+uA.y+vec2(5.2,1.3)-vec2(ts*.06,0.)))-.5;
  float n=fbm(sp*1.9+wq*3.4+uA.y*1.7); float n2=fbm(sp*4.8+wq*4.2+n*1.5+vec2(ts*.1,0.));
  float fall=1.-smoothstep(.1,1.,q+(n-.5)*.6);
  float dens=(n*.8+n2*.35)*(.2+1.1*fall);
  float th=mix(.34,.92,pow(k,1.2)); float ink=smoothstep(th,th+.26,dens)*smoothstep(0.,.04,k);
  float rim=smoothstep(th-.03,th+.02,dens)*(1.-smoothstep(th+.02,th+.11,dens));
  float vein=pow(clamp(1.-abs(2.*n2-1.),0.,1.),9.)*ink;
  float fl=uA.w, em=1.-smoothstep(.85,1.,length(L));
  if(uA.z<.5){ vec3 c=mix(vec3(.012,.003,.03),vec3(.07,.02,.15),n2*n2*1.6); o=vec4(c,clamp(ink*.94,0.,1.)*em); return; }
  float life=pow(1.-k,.6);
  float rn=fbm3(sp*3.3+uA.y*2.+vec2(ts*.25,0.)); float halo=smoothstep(th-.3,th,dens)*(1.-ink)*smoothstep(0.,.35,fall);
  vec3 rc=mix(vec3(.55,.28,1.),vec3(1.,.5,.88),n2);
  vec3 c=rc*rim*(.12+1.7*rn*rn+.9*fl)*life+vec3(.42,.2,.85)*halo*(.3+.5*fl)*life+mix(vec3(.5,.2,1.),vec3(1.,.6,.95),fl)*vein*(.7+1.5*fl)*life+vec3(.5,.25,.9)*ink*fl*.16+vec3(1.,.75,.97)*rim*1.1*exp(-ts*4.);
  o=vec4(c*em,1.); }

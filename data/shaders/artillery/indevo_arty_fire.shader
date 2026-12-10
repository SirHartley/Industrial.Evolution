vec3 ramp(float h){h=clamp(h,0.,1.4); vec3 c=mix(vec3(.16,.012,.008),vec3(.74,.10,.02),smoothstep(0.,.38,h)); c=mix(c,vec3(1.,.42,.06),smoothstep(.3,.68,h)); c=mix(c,vec3(1.,.80,.34),smoothstep(.62,1.,h)); c=mix(c,vec3(1.,.96,.82),smoothstep(1.05,1.35,h)); return c;}
void fx(){ vec2 l=L; float env=uA.y, seed=uA.z, gain=uA.w; float heat=0., cov=0.;
  if(uA.x<.5){ float r=length(l); vec2 p=l*uB.x;
    float n=fbm(rot(uT*.13)*p+seed); float n2=fbm(rot(-uT*.21)*p*2.1+seed*1.7+n*2.1+vec2(uT*.35,0.)); float n3=fbm3(p*4.5-vec2(0.,uT*.9)+n2*2.);
    float edge=r+(n-.5)*.7; cov=1.-smoothstep(.5,.88,edge); heat=cov*(.1+1.25*pow(n2,1.6)+.35*n3*n3)*(1.15-.5*r); }
  else { float x01=l.x*.5+.5; float grow=uB.y; float len=uB.x; vec2 p=vec2(x01*len-uT*2.6,l.y*1.6); float n=fbm(p+seed); float n2=fbm(vec2(x01*len*2.2-uT*4.4,l.y*3.4)+seed*2.3+n);
    float tg=fbm3(vec2(x01*len*5.-uT*7.,seed*3.+sign(l.y)*4.)); float wdt=(.22+.42*n+.36*tg*tg)*(1.-smoothstep(.72,1.,x01/max(grow,.001)))*smoothstep(0.,.03,x01)*(.75+.25*smoothstep(.0,.25,x01));
    float e=abs(l.y)/max(wdt,.001); cov=(1.-smoothstep(.35,1.,e))*step(x01,grow); float core=exp(-sq(l.y*7.));
    heat=cov*(.2+.78*n2*n2*1.6+.34*core*(.4+n))*(1.-.35*smoothstep(.3,1.,e)); float head=exp(-sq((x01-grow)*len*.55))*step(x01,grow)*uB.z; heat+=head*.9*cov; }
  heat*=env*gain; vec3 c=ramp(heat);
  if(uC.x>.5){ o=vec4(c*smoothstep(.72,1.25,heat),clamp((heat-.7)*1.2,0.,1.)*.55*env); }
  else o=vec4(c,clamp(cov*(.55+heat*1.6),0.,1.)*min(env*1.6,1.)); }

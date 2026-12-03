vec3 ramp(float h){h=clamp(h,0.,1.5); vec3 cold=uD.rgb*.22; vec3 c=mix(cold,uD.rgb,smoothstep(0.,.35,h)); c=mix(c,uC.rgb,smoothstep(.3,.72,h)); c=mix(c,mix(uC.rgb,vec3(1.),.55),smoothstep(.7,1.02,h)); c=mix(c,vec3(1.,.98,.94),smoothstep(1.08,1.4,h)); return c;}
void fx(){ vec2 l=L; float r=length(l); float k=uA.x; float grow=1.-pow(1.-k,4.); float R=.1+.54*grow; float an=atan(l.y,l.x);
  vec2 adv=l/max(r,.4); vec2 p=l*uB.x; float n=fbm(p-adv*(grow*1.3)+uA.y); float n2=fbm(rot(k*.9)*p*2.2-adv*grow*1.6+uA.y*1.3+n*1.9);
  float spk=fbm3(vec2(an*2.5+uA.y,uA.y))*.6+fbm3(vec2(an*8.,grow*2.+uA.y))*.4;
  float edge=r/R+(n-.5)*(.75+.35*k)-(spk-.35)*.5*(1.-k); float body=1.-smoothstep(.62,1.,edge);
  float temp=body*(1.25-.9*smoothstep(0.,1.,r/R))*(.32+1.05*n2)*(2.7*exp(-k*7.*uB.y)+.6*(1.-k))*uA.w;
  float rs=.08+.9*(1.-pow(1.-min(k*2.4,1.),2.)); float sh=exp(-sq((r-rs)/(.014+.05*k)))*max(1.-k*2.4,0.)*(.15+1.5*fbm3(vec2(an*4.,r*7.)+uA.y));
  if(uA.z>.5){ vec3 c=ramp(temp)*smoothstep(.85,1.4,temp)*.55+mix(uC.rgb,vec3(1.),.4)*sh*uB.w*.8; o=vec4(c,1.); }
  else { float sm=uB.z; vec3 smoke=mix(vec3(.07,.06,.06),vec3(.33,.27,.24),n2)*(.55+.9*n); vec3 c=mix(smoke,ramp(temp),smoothstep(.1,.42,temp));
    float a=body*mix(sm*(1.-smoothstep(.5,1.,k)),1.,smoothstep(.1,.5,temp)); o=vec4(c,clamp(a,0.,1.)); } }

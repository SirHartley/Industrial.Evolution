vec3 ramp(float h){h=clamp(h,0.,1.8); vec3 c=mix(vec3(.3,.03,.008),vec3(1.,.24,.03),smoothstep(0.,.28,h)); c=mix(c,vec3(1.,.58,.13),smoothstep(.22,.55,h)); c=mix(c,vec3(1.,.87,.52),smoothstep(.5,.9,h)); c=mix(c,vec3(1.,.985,.94),smoothstep(.85,1.25,h)); return c;}
float spike(vec2 p,float a,float len,float w){ vec2 d=vec2(cos(a),sin(a)); float u=dot(p,d), v=p.x*d.y-p.y*d.x; float k=clamp(u/len,0.,1.); float ww=w*(1.-k)*(1.-k)+.6;
  return smoothstep(-1.,3.,u)*pow(1.-k,1.3)*exp(-v*v/(ww*ww))*step(u,len); }
void fx(){ vec2 p=L*uB.x; float t=uA.x, seed=uA.y; float r=length(p);
  float g=1.-exp(-t/.012); float sc=g*(1.-.45*smoothstep(.03,.11,t)); float env=exp(-t/.036);
  float wob=.86+.28*fbm3(vec2(atan(p.y,p.x)*6.+seed,r*.05-t*12.));
  float h=spike(p,0.,uB.y*sc,10.)*1.5;
  h+=spike(p,1.36,uB.z*sc,6.5)+spike(p,-1.36,uB.z*sc,6.5);
  for(int i=0;i<7;i++){ float fi=float(i); float a=(h21(vec2(fi,seed))-.5)*1.5; float ln=uB.y*(.25+.4*h21(vec2(seed,fi+3.)))*sc; h+=spike(p,a,ln,4.5)*.75; }
  h=h*wob*env*2.1;
  h+=exp(-r*r/(225.*max(sc,.05)))*env*2.4;
  h+=exp(-sq(length(p-vec2(uB.y*.18,0.))/(uB.y*.34)))*.55*exp(-t/.07);
  h*=uA.w; o=vec4(ramp(h)*smoothstep(.02,.3,h),1.); }

float hfil(float an,float q){ float sw=an+3.2/max(q,.6)-uT*uB.y; float f1=fbm(vec2(sw*2.2+uA.y,q*1.7-uT*.4)); float f2=fbm(vec2(sw*5.+f1*2.,q*3.2+uA.y)); return pow(f1,1.4)*.7+pow(f2,2.2)*.9; }
void fx(){ vec2 l=L; float r=length(l), an=atan(l.y,l.x); float rc=uA.x; float heat=uA.z; float q=r/max(rc,.0001);
  if(uA.w<.5){ float core=1.-smoothstep(.9,1.02,q); float halo=(1.-smoothstep(1.,3.2,q))*.55; o=vec4(0.,0.,0.,max(core,halo)*uB.x); return; }
  float seam=smoothstep(1.3,2.9,abs(an)); float fil=seam<1.?hfil(an,q):0.; if(seam>0.) fil=mix(fil,hfil(an<0.?an+6.2832:an,q),seam);
  float disc=smoothstep(1.,1.12,q)*(1.-smoothstep(1.6,3.6,q)); float inner=exp(-sq((q-1.2)*2.6)); float dop=1.+.55*cos(an-uB.z);
  float b=disc*(.25+1.3*fil)*(.45+1.5*inner)*dop; float ph=exp(-sq((q-1.045)*26.))*1.4;
  vec3 hot=mix(vec3(1.,.72,.95),vec3(1.,.95,1.),heat), mid=mix(vec3(.82,.2,1.),vec3(1.,.5,.95),heat), cold=vec3(.2,.05,.62);
  vec3 c=mix(cold,mid,smoothstep(.15,.7,b)); c=mix(c,hot,smoothstep(.7,1.5,b)); c=c*b+hot*ph; o=vec4(c*uB.x,1.); }

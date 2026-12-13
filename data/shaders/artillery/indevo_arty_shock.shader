void fx(){ vec2 l=L; float r=length(l), an=atan(l.y,l.x), k=uA.x; float rs=.04+.94*(1.-pow(1.-k,2.6)); float seam=smoothstep(1.3,2.9,abs(an)), an2=an<0.?an+6.2832:an;
  float arc=1.; if(uA.w<3.2){float d=an-uA.z; d=atan(sin(d),cos(d)); arc=1.-smoothstep(uA.w*.86,uA.w,abs(d));}
  float nz=mix(fbm3(vec2(an*5.+uA.y,uA.y+k)),fbm3(vec2(an2*5.+uA.y,uA.y+k)),seam); float front=exp(-sq((r-rs)/(.008+.022*k)))*(.45+1.1*nz);
  float wk=smoothstep(rs-.2*(.35+k),rs,r)*step(r,rs); float wake=pow(wk,2.5); float st=pow(mix(fbm3(vec2(an*16.+uA.y,r*3.-k*4.)),fbm3(vec2(an2*16.+uA.y,r*3.-k*4.)),seam),2.2)*wake*2.6*uB.z;
  float a=(front+wake*.22+st)*pow(1.-k,1.4)*uB.y*arc; o=vec4(mix(uC.rgb,vec3(1.),front*.6)*a,1.); }

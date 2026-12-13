void fx(){ vec2 l=L; float r=length(l), an=atan(l.y,l.x); float d=an-uA.z; d=atan(sin(d),cos(d)); float rag=uB.w; float en=fbm(vec2(r*6.+uA.y,d*9.+uA.y))-.5; float arc=1.-smoothstep(mix(.8,.4,rag),mix(1.,1.15,rag),abs(d)/uA.w+en*.6*rag); float fr=uB.x; float k=uA.x;
  float inside=smoothstep(fr+.02,fr-.06,r)*smoothstep(0.,mix(.05,.22,rag),r); float st=fbm(vec2(an*mix(22.,7.,rag)+uA.y,r*2.2-uB.y)); float cl=fbm(l*mix(5.,7.,rag)+uA.y+vec2(uB.y*.3,0.)); float cl2=fbm(l*13.-vec2(uB.y*.5,0.)+cl*2.+uA.y);
  float body=mix(.05+.5*pow(st,2.2)+.25*cl*cl,.04+.22*pow(st,1.4)+.5*cl*cl2+.2*cl2*cl2,rag);
  float a=arc*inside*body*(1.-k)*(1.15-r)*uB.z; o=vec4(uC.rgb,clamp(a,0.,1.)); }

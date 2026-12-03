uniform sampler2D uS;
uniform vec4 uView;
uniform vec2 uVis;
uniform float uT;
uniform vec2 uShake;
uniform vec4 uRip[12];
uniform vec4 uRipB[12];
uniform vec4 uHaze[8];
uniform vec4 uLens[2];

float h21(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float vn(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h21(i),h21(i+vec2(1.,0.)),f.x),mix(h21(i+vec2(0.,1.)),h21(i+vec2(1.,1.)),f.x),f.y);}
vec2 toUV(vec2 w){return (w-uView.xy)/uView.zw*uVis;}

void main(){
  vec2 w=uView.xy+gl_TexCoord[0].xy/uVis*uView.zw; vec2 off=uShake; float ca=0.;
  for(int i=0;i<12;i++){vec4 r=uRip[i];vec4 b=uRipB[i]; if(b.x==0.)continue; vec2 d=w-r.xy; float l=length(d)+.001; vec2 n=d/l;
    float q=(l-r.z)/r.w; float g=exp(-q*q); float arc=1.;
    if(b.z<3.2){float an=atan(n.y,n.x)-b.y; an=atan(sin(an),cos(an)); arc=1.-smoothstep(b.z*.8,b.z,abs(an));}
    off-=n*b.x*q*g*1.65*arc; ca+=abs(b.x)*g*arc;}
  for(int i=0;i<8;i++){vec4 h=uHaze[i]; if(h.w==0.)continue; float l=length(w-h.xy)/h.z; float f=1.-smoothstep(.3,1.,l);
    vec2 nz=vec2(vn(w*.022+vec2(0.,uT*1.7)),vn(w*.022+vec2(31.7,uT*1.9)))-.5; off+=nz*h.w*f*2.;}
  for(int i=0;i<2;i++){vec4 e=uLens[i]; if(e.w==0.)continue; vec2 d=w-e.xy; float l=length(d)+.001; float f=1.-smoothstep(.55,1.,l/e.z);
    float pull=e.w*e.w/(l+e.w*.35); off-=d/l*min(pull,l*.96)*f; ca+=pull*f*.25;}
  vec2 uv=toUV(w+off); vec3 c;
  if(ca>1.5){float k=min(ca*.0035,.12); c.r=texture2D(uS,toUV(w+off*(1.+k))).r; c.g=texture2D(uS,uv).g; c.b=texture2D(uS,toUV(w+off*(1.-k))).b;}
  else c=texture2D(uS,uv).rgb;
  gl_FragColor=vec4(c,1.);
}


void main() {
	o = vec4(0.);
	fx();
	gl_FragColor = vec4(o.rgb, o.a * uAlpha);
}

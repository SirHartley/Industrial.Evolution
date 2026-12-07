uniform vec2 uAnchor;

varying vec2 vw;

void main() {
#ifdef IE_NOISE_PROBE
	gl_Position = gl_Vertex;
#else
	gl_Position = ftransform();
#endif
	vw = gl_Vertex.xy - uAnchor;
}

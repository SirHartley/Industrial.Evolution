uniform vec2 uAnchor;

varying vec2 vw;

void main() {
	gl_Position = ftransform();
	vw = gl_Vertex.xy - uAnchor;
}

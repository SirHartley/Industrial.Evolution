uniform vec2 uO;

varying vec2 vUV;
varying vec2 vW;

void main() {
	gl_Position = ftransform();
	vUV = gl_MultiTexCoord0.xy;
	vW = gl_Vertex.xy - uO;
}

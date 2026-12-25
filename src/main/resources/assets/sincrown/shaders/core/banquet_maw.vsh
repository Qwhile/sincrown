#version 150

in vec3 Position;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;

out vec2 skyUV;
out vec3 localRay;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    skyUV = UV0;
    // Reconstruct the original sphere vertices before RiftSky's camera and yaw transforms.
    // Perspective interpolation then gives continuous rays even at the panorama seam.
    vec2 angle = UV0 * vec2(6.28318530718, 3.14159265359);
    localRay = vec3(cos(angle.x) * sin(angle.y), cos(angle.y), sin(angle.x) * sin(angle.y));
}

/* Emma 3D portrait rig — Three.js r160. Original portrait remains the identity reference/fallback. */
(() => {
  "use strict";
  const instances = new Map();
  function makeEmma3D(face) {
    if (!window.THREE || instances.has(face)) return;
    const THREE = window.THREE;
    const width = Math.max(160, face.clientWidth || 220);
    const height = Math.max(190, face.clientHeight || 250);
    let renderer;
    try {
      renderer = new THREE.WebGLRenderer({ alpha: true, antialias: true, powerPreference: "low-power" });
    } catch (error) {
      face.classList.add("emma-3d-fallback");
      return;
    }
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
    renderer.setSize(width, height, false);
    renderer.outputColorSpace = THREE.SRGBColorSpace;
    renderer.domElement.className = "emma-3d-canvas";
    renderer.domElement.setAttribute("aria-hidden", "true");
    face.appendChild(renderer.domElement);
    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(32, width / height, 0.1, 30);
    camera.position.set(0, 0.1, 7.4);
    const root = new THREE.Group();
    scene.add(root);
    scene.add(new THREE.HemisphereLight(0xe4efff, 0x392b2c, 2));
    const key = new THREE.DirectionalLight(0xffe6d3, 2.4); key.position.set(-3, 4, 6); scene.add(key);
    const fill = new THREE.DirectionalLight(0x9ec8ff, 1); fill.position.set(4, 1, -3); scene.add(fill);
    const skin = new THREE.MeshStandardMaterial({ color: 0xf0c2ad, roughness: .78 });
    const hair = new THREE.MeshStandardMaterial({ color: 0x56372e, roughness: .88 });
    const darkHair = new THREE.MeshStandardMaterial({ color: 0x30201f, roughness: .95 });
    const shirt = new THREE.MeshStandardMaterial({ color: 0x171a20, roughness: .92 });
    const sphere = new THREE.SphereGeometry(1, 32, 24);
    const shoulders = new THREE.Mesh(new THREE.SphereGeometry(1, 32, 20), shirt);
    shoulders.scale.set(1.48, .66, .64); shoulders.position.set(0, -1.53, -.08); root.add(shoulders);
    const neck = new THREE.Mesh(sphere, skin); neck.scale.set(.36, .65, .34); neck.position.set(0, -1.02, .02); root.add(neck);
    const hairBack = new THREE.Mesh(sphere, hair); hairBack.scale.set(1.02, 1.43, .55); hairBack.position.set(0, .02, -.22); root.add(hairBack);
    const skull = new THREE.Mesh(sphere, skin); skull.scale.set(.82, 1.12, .68); skull.position.set(0, .08, .08); root.add(skull);
    const earL = new THREE.Mesh(sphere, skin); earL.scale.set(.16, .27, .12); earL.position.set(-.81, -.02, .08); root.add(earL);
    const earR = earL.clone(); earR.position.x = .81; root.add(earR);
    const cap = new THREE.Mesh(new THREE.SphereGeometry(1, 32, 20, 0, Math.PI * 2, 0, Math.PI * .56), hair);
    cap.scale.set(.9, 1.08, .72); cap.position.set(0, .17, .03); root.add(cap);
    for (const side of [-1, 1]) for (let i = 0; i < 7; i++) {
      const curl = new THREE.Mesh(new THREE.SphereGeometry(.19 + (i % 3) * .025, 16, 12), i % 2 ? hair : darkHair);
      curl.scale.set(.82, 1.8, .72); curl.position.set(side * (.72 + .09 * Math.sin(i)), .48 - i * .19, .23 + .035 * (i % 2)); root.add(curl);
    }
    const bg = getComputedStyle(face).backgroundImage;
    const match = bg.match(/url\(["']?(.*?)["']?\)/);
    if (match && match[1]) {
      const image = new Image();
      image.onload = () => {
        if (disposed) return;
        const texture = new THREE.Texture(image); texture.colorSpace = THREE.SRGBColorSpace; texture.needsUpdate = true;
        const geo = new THREE.PlaneGeometry(1.54, 2.18, 18, 24);
        const pos = geo.attributes.position;
        for (let i = 0; i < pos.count; i++) { const x = pos.getX(i); pos.setZ(i, -.18 * (1 - (x / .77) ** 2)); }
        geo.computeVertexNormals();
        const material = new THREE.MeshBasicMaterial({ map: texture, transparent: true, side: THREE.DoubleSide, depthWrite: false });
        const portrait = new THREE.Mesh(geo, material); portrait.position.set(0, .02, .72); root.add(portrait);
        face.classList.add("emma-3d-ready");
      };
      image.onerror = () => face.classList.add("emma-3d-fallback");
      image.src = match[1];
    }
    // Depth-based mouth geometry follows Kokoro viseme and playback-energy callbacks.
    const mouthGroup = new THREE.Group();
    mouthGroup.position.set(0, -.43, .91);
    const mouthOuter = new THREE.Mesh(new THREE.SphereGeometry(1, 24, 16), new THREE.MeshBasicMaterial({ color: 0x321720 }));
    mouthOuter.scale.set(.145, .025, .025);
    mouthGroup.add(mouthOuter);
    const mouthInner = new THREE.Mesh(new THREE.SphereGeometry(1, 20, 12), new THREE.MeshBasicMaterial({ color: 0x9b5960 }));
    mouthInner.scale.set(.105, .012, .012);
    mouthInner.position.z = .012;
    mouthGroup.add(mouthInner);
    root.add(mouthGroup);
    const state = { name: "idle", mouth: 0, width: 1, t: 0 };
    const resize = () => {
      if (disposed) return;
      const w = Math.max(160, face.clientWidth || 220), h = Math.max(190, face.clientHeight || 250);
      camera.aspect = w / h; camera.updateProjectionMatrix(); renderer.setSize(w, h, false);
    };
    const observer = new ResizeObserver(resize); observer.observe(face);
    const reducedMotion = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    let frame = 0, disposed = false, contextLost = false, inView = true;
    function shouldRun() { return !disposed && !contextLost && !document.hidden && inView && !reducedMotion; }
    function stop() { if (frame) cancelAnimationFrame(frame); frame = 0; }
    function animate() {
      if (!shouldRun()) { stop(); return; }
      frame = requestAnimationFrame(animate);
      state.t += .016;
      const talking = state.name === "speaking", listening = state.name === "listening";
      root.rotation.y += ((Math.sin(state.t * .42) * .12 + (listening ? .035 : 0)) - root.rotation.y) * .035;
      root.rotation.x += (Math.sin(state.t * .7) * .025 - root.rotation.x) * .04;
      root.position.y = Math.sin(state.t * 1.25) * .025 + (talking ? Math.sin(state.t * 8) * .012 : 0);
      const mouthOpen = Math.max(0, Math.min(1, state.mouth));
      mouthGroup.scale.set(Math.max(.55, state.width), .35 + mouthOpen * 2.8, 1);
      mouthGroup.visible = mouthOpen > .025;
      renderer.render(scene, camera);
    }
    function resume() { if (shouldRun() && !frame) animate(); }
    const onVisibility = () => document.hidden ? stop() : resume();
    const onContextLost = event => {
      event.preventDefault(); contextLost = true; stop();
      face.classList.add("emma-3d-fallback");
      face.classList.remove("emma-3d-ready");
    };
    const onContextRestored = () => {
      contextLost = false; face.classList.remove("emma-3d-fallback"); resize(); resume();
    };
    renderer.domElement.addEventListener("webglcontextlost", onContextLost, false);
    renderer.domElement.addEventListener("webglcontextrestored", onContextRestored, false);
    document.addEventListener("visibilitychange", onVisibility);
    const intersection = "IntersectionObserver" in window ? new IntersectionObserver(entries => {
      inView = !!entries[0]?.isIntersecting;
      inView ? resume() : stop();
    }, { threshold: .01 }) : null;
    if (intersection) intersection.observe(face);
    const instance = {
      setState(s) { state.name = s; },
      setMouth(open, w) { state.mouth = Math.max(0, Math.min(1, open)); state.width = w || 1; },
      destroy() {
        if (disposed) return;
        disposed = true; stop(); observer.disconnect(); intersection?.disconnect();
        document.removeEventListener("visibilitychange", onVisibility);
        renderer.domElement.removeEventListener("webglcontextlost", onContextLost);
        renderer.domElement.removeEventListener("webglcontextrestored", onContextRestored);
        scene.traverse(object => {
          if (object.geometry) object.geometry.dispose();
          if (object.material) (Array.isArray(object.material) ? object.material : [object.material]).forEach(material => {
            if (material.map) material.map.dispose();
            material.dispose();
          });
        });
        renderer.dispose(); renderer.domElement.remove();
        instances.delete(face);
      }
    };
    instances.set(face, instance);
    resume();
  }
  function init() { document.querySelectorAll(".emma-avatar").forEach(makeEmma3D); }
  window.Emma3D = {
    init,
    setState(state) { instances.forEach(x => x.setState(state)); },
    setMouth(open, width) { instances.forEach(x => x.setMouth(open, width)); },
    destroy() { [...instances.values()].forEach(x => x.destroy()); },
    status() { return { available: !!window.THREE, active: instances.size }; }
  };
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", init, { once: true });
  else init();
  window.addEventListener("load", init, { once: true });
})();

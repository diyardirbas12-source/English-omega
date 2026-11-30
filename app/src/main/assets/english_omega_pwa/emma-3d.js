/* Emma 3D portrait rig — Three.js r160. The original portrait remains the face texture/fallback. */
(() => {
  "use strict";
  const instances = new Map();
  function makeEmma3D(face) {
    if (!window.THREE || instances.has(face)) return;
    const THREE = window.THREE;
    const width = Math.max(160, face.clientWidth || 220);
    const height = Math.max(190, face.clientHeight || 250);
    const renderer = new THREE.WebGLRenderer({ alpha: true, antialias: true, powerPreference: "low-power" });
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
    scene.add(new THREE.HemisphereLight(0xe4efff, 0x392b2c, 2.0));
    const key = new THREE.DirectionalLight(0xffe6d3, 2.4); key.position.set(-3, 4, 6); scene.add(key);
    const fill = new THREE.DirectionalLight(0x9ec8ff, 1.0); fill.position.set(4, 1, -3); scene.add(fill);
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
    const earL = new THREE.Mesh(sphere, skin); earL.scale.set(.16,.27,.12); earL.position.set(-.81,-.02,.08); root.add(earL);
    const earR = earL.clone(); earR.position.x=.81; root.add(earR);
    const cap = new THREE.Mesh(new THREE.SphereGeometry(1,32,20,0,Math.PI*2,0,Math.PI*.56),hair);
    cap.scale.set(.9,1.08,.72); cap.position.set(0,.17,.03); root.add(cap);
    // Soft curls framing both sides of the portrait.
    for (let side of [-1,1]) for(let i=0;i<7;i++) {
      const curl = new THREE.Mesh(new THREE.SphereGeometry(.19 + (i%3)*.025,16,12), i%2 ? hair : darkHair);
      curl.scale.set(.82,1.8,.72); curl.position.set(side*(.72 + .09*Math.sin(i)), .48-i*.19, .23 + .035*(i%2)); root.add(curl);
    }
    // A gently curved image surface keeps the original Emma portrait recognisable while adding real depth and head rotation.
    const bg = getComputedStyle(face).backgroundImage;
    const match = bg.match(/url\(["']?(.*?)["']?\)/);
    if (match && match[1]) {
      const image = new Image();
      image.onload = () => {
        const texture = new THREE.Texture(image); texture.colorSpace = THREE.SRGBColorSpace; texture.needsUpdate = true;
        const geo = new THREE.PlaneGeometry(1.54, 2.18, 18, 24);
        const pos = geo.attributes.position;
        for(let i=0;i<pos.count;i++){const x=pos.getX(i);pos.setZ(i,-.18*(1-(x/.77)**2));}
        geo.computeVertexNormals();
        const material = new THREE.MeshBasicMaterial({map:texture, transparent:true, side:THREE.DoubleSide, depthWrite:false});
        const portrait = new THREE.Mesh(geo,material); portrait.position.set(0,.02,.72); root.add(portrait);
        face.classList.add("emma-3d-ready");
      };
      image.onerror = () => face.classList.add("emma-3d-fallback");
      image.src = match[1];
    }
    const state = { name:"idle", mouth:0, width:1, blink:0, t:0, look:0 };
    const resize = () => {
      const w=Math.max(160,face.clientWidth||220), h=Math.max(190,face.clientHeight||250);
      camera.aspect=w/h; camera.updateProjectionMatrix(); renderer.setSize(w,h,false);
    };
    const observer = new ResizeObserver(resize); observer.observe(face);
    let frame=0, active=true;
    function animate() {
      if(!active)return;
      frame=requestAnimationFrame(animate);
      state.t += .016;
      const talking=state.name==="speaking";
      const listening=state.name==="listening";
      root.rotation.y += ((Math.sin(state.t*.42)*.12 + (listening?.035:0))-root.rotation.y)*.035;
      root.rotation.x += ((Math.sin(state.t*.7)*.025)-root.rotation.x)*.04;
      root.position.y = Math.sin(state.t*1.25)*.025 + (talking?Math.sin(state.t*8)*.012:0);
      renderer.render(scene,camera);
    }
    animate();
    instances.set(face,{setState(s){state.name=s;},setMouth(open,w){state.mouth=Math.max(0,Math.min(1,open));state.width=w||1;},destroy(){active=false;cancelAnimationFrame(frame);observer.disconnect();renderer.dispose();}});
  }
  function init(){document.querySelectorAll(".emma-avatar").forEach(makeEmma3D);}
  window.Emma3D = {
    init,
    setState(state){instances.forEach(x=>x.setState(state));},
    setMouth(open,width){instances.forEach(x=>x.setMouth(open,width));},
    status(){return {available:!!window.THREE,active:instances.size};}
  };
  if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",init,{once:true});else init();
  window.addEventListener("load",init,{once:true});
})();

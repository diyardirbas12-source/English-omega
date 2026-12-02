/* Emma procedural 3D facial rig — Three.js r160.
 * Independent facial geometry replaces the former portrait texture overlay.
 * Facial proportions are a first rig pass and require visual comparison with the approved reference.
 */
(() => {
  "use strict";
  const instances = new Map();
  const clamp=(v,a=0,b=1)=>Math.max(a,Math.min(b,Number(v)||0));
  function makeEmma3D(face) {
    if (!window.THREE || instances.has(face)) return;
    const T=window.THREE, w=Math.max(160,face.clientWidth||220), h=Math.max(190,face.clientHeight||250);
    let renderer;
    try { renderer=new T.WebGLRenderer({alpha:true,antialias:true,powerPreference:"low-power"}); }
    catch(e){ face.classList.add("emma-3d-fallback"); return; }
    renderer.setPixelRatio(Math.min(window.devicePixelRatio||1,1.25));
    renderer.setSize(w,h,false); renderer.outputColorSpace=T.SRGBColorSpace;
    renderer.domElement.className="emma-3d-canvas"; renderer.domElement.setAttribute("aria-hidden","true"); face.appendChild(renderer.domElement);
    const scene=new T.Scene(), camera=new T.PerspectiveCamera(29,w/h,.1,30);
    camera.position.set(0,.05,7.2);
    const root=new T.Group(); scene.add(root);
    const modelRoot=new T.Group(); scene.add(modelRoot); modelRoot.visible=false;
    scene.add(new T.HemisphereLight(0xeaf2ff,0x44302d,2.1));
    const key=new T.DirectionalLight(0xffe2d0,2.3); key.position.set(-3,4,6); scene.add(key);
    const fill=new T.DirectionalLight(0x9ec8ff,1.1); fill.position.set(4,1,-3); scene.add(fill);
    const skin=new T.MeshStandardMaterial({color:0xe9bda9,roughness:.82});
    const skinLight=new T.MeshStandardMaterial({color:0xf1cbb8,roughness:.75});
    const hair=new T.MeshStandardMaterial({color:0x49302b,roughness:.92});
    const hairHi=new T.MeshStandardMaterial({color:0x65443a,roughness:.9});
    const white=new T.MeshStandardMaterial({color:0xf3eee8,roughness:.4});
    const iris=new T.MeshStandardMaterial({color:0x5b746b,roughness:.35});
    const pupil=new T.MeshStandardMaterial({color:0x171b20,roughness:.25});
    const lip=new T.MeshStandardMaterial({color:0x995b60,roughness:.62});
    const mouthDark=new T.MeshBasicMaterial({color:0x28151b});
    const shirt=new T.MeshStandardMaterial({color:0x202632,roughness:.95});
    const sphere=new T.SphereGeometry(1,32,24);
    const mesh=(geo,mat,parent=root)=>{const m=new T.Mesh(geo,mat);parent.add(m);return m};
    const ellipsoid=(mat,pos,scale,parent=root)=>{const m=mesh(sphere,mat,parent);m.position.set(...pos);m.scale.set(...scale);return m;};
    // Neck, shoulders and hair mass.
    ellipsoid(shirt,[0,-1.62,-.1],[1.45,.62,.62]);
    ellipsoid(skin,[0,-1.04,.02],[.34,.62,.32]);
    ellipsoid(hair,[0,.02,-.24],[.91,1.28,.57]);
    // Tapered, independently shaded head mesh (not a flat image plane).
    const headGeo=new T.SphereGeometry(1,48,40), p=headGeo.attributes.position;
    for(let i=0;i<p.count;i++){const y=p.getY(i);const taper=1-.19*clamp((-y-.05)/.95);p.setX(i,p.getX(i)*taper);p.setZ(i,p.getZ(i)*(1-.08*clamp((-y-.1)/.9)));}
    headGeo.computeVertexNormals();
    const head=mesh(headGeo,skinLight); head.scale.set(.79,1.08,.68); head.position.set(0,.03,.02);
    // Hair cap and side locks.
    const cap=mesh(new T.SphereGeometry(1,40,28,0,Math.PI*2,0,Math.PI*.57),hair);
    cap.scale.set(.86,1.08,.72); cap.position.set(0,.18,.015);
    for(const side of [-1,1]) for(let i=0;i<8;i++){
      const lock=ellipsoid(i%3===0?hairHi:hair,[side*(.72+.035*Math.sin(i)),.38-i*.17,.12],[.15,.34,.19]);
      lock.rotation.z=side*-.12;
    }
    // Ears and simple inner-ear relief.
    for(const side of [-1,1]){
      ellipsoid(skin,[side*.79,-.03,.01],[.15,.24,.13]);
      ellipsoid(lip,[side*.805,-.04,.125],[.055,.11,.018]);
    }
    // Facial controls are grouped so expressions can alter actual geometry.
    const eyes=[];
    for(const side of [-1,1]){
      const eye=new T.Group(); eye.position.set(side*.315,.19,.565); root.add(eye);
      ellipsoid(white,[0,0,0],[.205,.112,.075],eye);
      ellipsoid(iris,[side*-.012,-.005,.064],[.066,.071,.025],eye);
      ellipsoid(pupil,[side*-.012,-.005,.085],[.031,.043,.012],eye);
      ellipsoid(new T.MeshBasicMaterial({color:0xffffff}),[side*-.026,.025,.096],[.016,.018,.008],eye);
      const lid=ellipsoid(skin,[0,.105,.055],[.218,.09,.08],eye);
      const brow=ellipsoid(hair,[0,.205,.015],[.22,.045,.055],eye); brow.rotation.z=side*.08;
      eyes.push({eye,lid,brow,side});
    }
    // Nose bridge, tip and nostril wings.
    const nose=ellipsoid(skin,[0,-.015,.64],[.105,.27,.12]); nose.rotation.x=-.08;
    ellipsoid(skinLight,[0,-.17,.73],[.135,.105,.13]);
    for(const side of [-1,1]) ellipsoid(skin,[side*.105,-.19,.695],[.065,.055,.07]);
    // Mouth cavity, upper/lower lip and a small articulated jaw.
    const mouth=new T.Group(); mouth.position.set(0,-.39,.625); root.add(mouth);
    const cavity=ellipsoid(mouthDark,[0,0,.018],[.17,.035,.035],mouth);
    const upper=ellipsoid(lip,[0,.027,.045],[.18,.027,.045],mouth);
    const lower=ellipsoid(lip,[0,-.035,.047],[.155,.025,.04],mouth);
    const teeth=ellipsoid(white,[0,.002,.078],[.115,.012,.008],mouth);
    const jaw=new T.Group(); jaw.position.set(0,-.43,.57); root.add(jaw);
    ellipsoid(skin,[0,-.15,0],[.32,.19,.045],jaw);
    const state={name:"idle",mouth:0,width:1,viseme:"rest",t:0,blink:0,expression:"neutral"};
    const visemePresets={rest:[0,1],neutral:[0,1],open:[.62,.96],wide:[.12,1.32],round:[.42,.72],closed:[0,.82],teeth:[.2,1.02]};
    let modelLoaded=false,modelMixer=null,modelMorphTargets=[];
    const modelClock=new T.Clock();
    let modelHeadBone=null,modelJawBone=null,modelEyeBones=[];
    const morphAliases={
      open:["jawopen","mouthopen","visemeaa","aa"],
      wide:["mouthwide","mouthsmile","mouthsmileleft","mouthsmileright","mouthstretchleft","mouthstretchright","visemee","visemei"],
      round:["mouthfunnel","mouthpucker","visemeo","visemeu"],
      closed:["mouthclose","visemepp","pp"],
      teeth:["visemeff","visemeth","mouthteeth"]
    };
    function setMorphGroup(aliases,value){
      if(!modelLoaded)return;
      for(const item of modelMorphTargets){
        const weights=item.mesh.morphTargetInfluences;
        if(!weights)continue;
        for(const alias of aliases){
          const index=item.names[alias];
          if(index!==undefined)weights[index]=clamp(value);
        }
      }
    }
    const mouthMorphNames=[...new Set(Object.values(morphAliases).flat())];
    function applyModelViseme(shape){
      if(!modelLoaded)return;
      setMorphGroup(mouthMorphNames,0);
      const aliases=morphAliases[shape]||[];
      const amount=shape==="closed"?.92:shape==="round"?.78:shape==="wide"?.72:.78;
      setMorphGroup(aliases,amount);
    }
    function applyModelBlink(amount){
      setMorphGroup(["eyeblinkleft","eyeblinkright","eyeblink"],amount);
    }
    function applyModelExpression(expression){
      const presets={
        neutral:{smile:0,frown:0,brow:0,wide:0},
        happy:{smile:.58,frown:0,brow:.12,wide:0},
        sad:{smile:0,frown:.48,brow:.42,wide:0},
        surprised:{smile:0,frown:0,brow:.72,wide:.65},
        thinking:{smile:0,frown:0,brow:.28,wide:.12}
      };
      const p=presets[expression]||presets.neutral;
      setMorphGroup(["mouthsmileleft","mouthsmileright"],p.smile);
      setMorphGroup(["mouthfrownleft","mouthfrownright"],p.frown);
      setMorphGroup(["browinnerup","browouterupleft","browouterupright"],p.brow);
      setMorphGroup(["eyewideleft","eyewideright"],p.wide);
    }
    const resize=()=>{if(disposed)return;const W=Math.max(160,face.clientWidth||220),H=Math.max(190,face.clientHeight||250);camera.aspect=W/H;camera.updateProjectionMatrix();renderer.setSize(W,H,false);};
    const observer=typeof ResizeObserver!=="undefined"?new ResizeObserver(resize):null; observer?.observe(face); window.addEventListener("resize",resize,{passive:true});
    const reduced=!!(window.matchMedia&&window.matchMedia("(prefers-reduced-motion: reduce)").matches);
    let frame=0,disposed=false,contextLost=false,inView=true;
    function loadBaseModel(){
      face.dataset.emmaModelStatus="loading";
      if(!T.GLTFLoader){face.dataset.emmaModelStatus="loader-missing";return;}
      const loader=new T.GLTFLoader();
      const loadAsset=(assetPath,fallback=false)=>loader.load(assetPath,gltf=>{
        if(disposed)return;
        const model=gltf.scene;
        model.updateMatrixWorld(true);
        const bounds=new T.Box3().setFromObject(model);
        const size=bounds.getSize(new T.Vector3());
        const center=bounds.getCenter(new T.Vector3());
        if(!size.y||!Number.isFinite(size.y)){
          if(!fallback){
            face.dataset.emmaModelStatus="production-model-invalid";
            loadAsset("./emma-assets/emma-base-rigged.glb",true);
            return;
          }
          face.dataset.emmaModelStatus="invalid-bounds";
          return;
        }
        let headBone=null;
        modelJawBone=null; modelEyeBones=[];
        model.traverse(object=>{
          if(!object.isBone)return;
          if(/head/i.test(object.name)&&!headBone)headBone=object;
          if(/jaw|mandible/i.test(object.name)&&!modelJawBone)modelJawBone=object;
          if(/eye/i.test(object.name))modelEyeBones.push({bone:object,side:/left|\.l$/i.test(object.name)?-1:1});
        });
        modelHeadBone=headBone;
        const headAnchor=new T.Vector3();
        if(headBone)headBone.getWorldPosition(headAnchor);
        const focusY=headBone?headAnchor.y:bounds.min.y+size.y*.9;
        const scale=4.4/size.y;
        model.scale.setScalar(scale);
        model.position.set(-center.x*scale,-focusY*scale+.35,-center.z*scale);
        camera.position.set(0,.35,7.2);
        camera.lookAt(0,.35,0);
        camera.updateProjectionMatrix();
        modelRoot.add(model);
        modelMorphTargets=[];
        model.traverse(object=>{
          if(object.isMesh&&object.morphTargetDictionary&&object.morphTargetInfluences){
            const names={};
            for(const [name,index] of Object.entries(object.morphTargetDictionary))names[name.toLowerCase().replace(/[^a-z0-9]/g,"")]=index;
            modelMorphTargets.push({mesh:object,names});
          }
        });
        if(gltf.animations?.length)modelMixer=new T.AnimationMixer(model);
        const supportedShapes=Object.keys(morphAliases).filter(shape=>modelMorphTargets.some(item=>(morphAliases[shape]||[]).some(alias=>item.names[alias]!==undefined)));
        const hasUsableFacialRig=supportedShapes.includes("open")&&supportedShapes.includes("closed")&&(supportedShapes.includes("round")||supportedShapes.includes("wide"));
        modelLoaded=true;
        modelRoot.visible=true;
        // Only an approved production GLB is loaded; otherwise the base rig remains the safe fallback.
        // Procedural geometry remains the fallback only when GLB loading fails.
        root.visible=false;
        face.dataset.emmaModelStatus=hasUsableFacialRig?"loaded":"loaded-static-no-visemes";
        face.dataset.emmaModelReason=hasUsableFacialRig?"":"Model is visible; mouth morphs are not available, so phoneme-driven lip sync is not active on this mesh.";
        face.dataset.emmaAnimationClips=gltf.animations.map(clip=>clip.name).join(",");
        face.dataset.emmaMorphTargets=String(modelMorphTargets.reduce((n,item)=>n+Object.keys(item.names).length,0));
        face.dataset.emmaSupportedVisemes=supportedShapes.join(",");
        applyModelViseme(state.viseme);
        renderer.render(scene,camera);
      },undefined,error=>{
        if(!fallback){
          face.dataset.emmaModelStatus="production-model-unavailable";
          console.warn("Approved Emma production GLB unavailable; loading untouched base rig.",error);
          loadAsset("./emma-assets/emma-base-rigged.glb",true);
          return;
        }
        face.dataset.emmaModelStatus="load-failed";
        console.warn("Emma base GLB load failed; keeping procedural fallback.",error);
      });
      // The reference-matched production GLB is not approved/packaged yet.
      // Load the verified 12.9 MB base rig directly; never request a missing asset.
      face.dataset.emmaModelSource="emma-base-rigged.glb";
      loadAsset("./emma-assets/emma-base-rigged.glb",true);
    }
    loadBaseModel();
    function canRun(){return !disposed&&!contextLost&&!document.hidden&&inView&&!reduced;}
    function stop(){if(frame)cancelAnimationFrame(frame);frame=0;}
    function animate(){
      if(!canRun()){stop();return;} frame=requestAnimationFrame(animate); state.t+=.016;
      const talking=state.name==="speaking", listening=state.name==="listening", thinking=state.name==="thinking";
      root.rotation.y+=(Math.sin(state.t*.38)*.10+(listening ? .035 : 0)-root.rotation.y)*.035;
      root.rotation.x+=(Math.sin(state.t*.65)*.018-root.rotation.x)*.04;
      root.position.y=Math.sin(state.t*1.1)*.018+(talking?Math.sin(state.t*7)*.008:0);
      modelRoot.rotation.y=root.rotation.y; modelRoot.rotation.x=root.rotation.x; modelRoot.position.y=root.position.y;
      // Animate the actual GLB head/eyes when the source skeleton exposes those bones.
      if(modelHeadBone){
        modelHeadBone.rotation.y=Math.sin(state.t*.42)*.045+(listening?.055:0)+(thinking?-.035:0);
        modelHeadBone.rotation.x=Math.sin(state.t*.7)*.018+(talking?Math.sin(state.t*2.8)*.012:0);
      }
      if(modelJawBone)modelJawBone.rotation.x=-clamp(state.mouth)*.18;
      for(const eye of modelEyeBones){
        eye.bone.rotation.y=Math.sin(state.t*.65)*.025*eye.side;
        eye.bone.rotation.x=Math.sin(state.t*.5)*.012;
      }
      if(modelMixer)modelMixer.update(modelClock.getDelta());
      const preset=visemePresets[state.viseme]||visemePresets.neutral;
      const o=state.viseme==="closed"?Math.min(state.mouth,.025):clamp(Math.max(state.mouth,preset[0]));
      const width=clamp(state.width*preset[1],.55,1.45);
      cavity.scale.set(.17*width,.012+o*.085,.035);
      upper.scale.set(.18*width,.018+o*.012,.045);
      lower.scale.set(.155*width,.018+o*.026,.04); lower.position.y=-.035-o*.018;
      teeth.scale.set(.115*width,state.viseme==="teeth"?.012:.001,.008);
      jaw.rotation.x=-o*.16;
      const blink=Math.max(state.blink,state.t%4.7<.14?Math.sin((state.t%4.7)/.14*Math.PI):0);
      applyModelBlink(blink);
      applyModelExpression(state.expression);
      for(const e of eyes){e.eye.scale.y=1-blink*.88;e.lid.position.y=.105-blink*.035;e.brow.position.y=.205+(thinking ? .025 : 0)+(listening ? .012 : 0);e.brow.rotation.z=(e.side<0?-.08:.08)+(thinking?(e.side<0?.08:-.08):0);}
      renderer.render(scene,camera);
    }
    function resume(){if(canRun()&&!frame)animate();}
    const onVisibility=()=>document.hidden?stop():resume();
    const onLost=e=>{e.preventDefault();contextLost=true;stop();face.classList.add("emma-3d-fallback");face.classList.remove("emma-3d-ready");};
    const onRestored=()=>{contextLost=false;face.classList.remove("emma-3d-fallback");face.classList.add("emma-3d-ready");resize();renderer.render(scene,camera);resume();};
    renderer.domElement.addEventListener("webglcontextlost",onLost,false);
    renderer.domElement.addEventListener("webglcontextrestored",onRestored,false);
    document.addEventListener("visibilitychange",onVisibility);
    const intersection="IntersectionObserver"in window?new IntersectionObserver(entries=>{inView=!!entries[0]?.isIntersecting;inView?resume():stop();},{threshold:.01}):null;
    intersection?.observe(face);
    const instance={
      setState(s){state.name=s;},
      setMouth(open,widthValue){state.mouth=clamp(open);state.width=clamp(widthValue||1,.55,1.45);},
      setViseme(v){const key=String(v||"neutral").toLowerCase();state.viseme=Object.hasOwn(visemePresets,key)?key:"neutral";applyModelViseme(state.viseme);},
      setExpression(v){state.expression=String(v||"neutral");applyModelExpression(state.expression);},
      blink(){state.blink=1;setTimeout(()=>{if(!disposed)state.blink=0;},130);},
      destroy(){if(disposed)return;disposed=true;stop();observer?.disconnect();window.removeEventListener("resize",resize);intersection?.disconnect();document.removeEventListener("visibilitychange",onVisibility);renderer.domElement.removeEventListener("webglcontextlost",onLost);renderer.domElement.removeEventListener("webglcontextrestored",onRestored);scene.traverse(o=>{if(o.geometry)o.geometry.dispose();if(o.material)(Array.isArray(o.material)?o.material:[o.material]).forEach(m=>{if(m.map)m.map.dispose();m.dispose();});});renderer.dispose();renderer.domElement.remove();instances.delete(face);}
    };
    instances.set(face,instance);face.classList.add("emma-3d-ready");renderer.render(scene,camera);resume();
  }
  function init(){document.querySelectorAll(".emma-avatar").forEach(makeEmma3D);}
  window.Emma3D={
    init,
    setState(s){instances.forEach(x=>x.setState(s));},
    setMouth(o,w){instances.forEach(x=>x.setMouth(o,w));},
    setViseme(v){instances.forEach(x=>x.setViseme(v));},
    setExpression(v){instances.forEach(x=>x.setExpression(v));},
    blink(){instances.forEach(x=>x.blink());},
    destroy(){[...instances.values()].forEach(x=>x.destroy());},
    status(){const faces=[...instances.keys()];return{available:!!window.THREE,loaderAvailable:!!window.THREE?.GLTFLoader,active:instances.size,modelLoaded:faces.some(face=>["loaded","loaded-static-no-visemes"].includes(face.dataset.emmaModelStatus)),modelVisible:faces.some(face=>["loaded","loaded-static-no-visemes"].includes(face.dataset.emmaModelStatus)),modelStatus:faces.map(face=>face.dataset.emmaModelStatus||"unknown"),headBoneAvailable:!!modelHeadBone,jawBoneAvailable:!!modelJawBone,eyeBoneCount:modelEyeBones.length,morphTargetCount:faces.reduce((n,face)=>n+Number(face.dataset.emmaMorphTargets||0),0),animationClips:faces.map(face=>face.dataset.emmaAnimationClips||"").filter(Boolean),facialRig:faces.map(face=>face.dataset.emmaModelStatus==="loaded"?"GLB visemes active":face.dataset.emmaModelStatus==="loaded-static-no-visemes"?"Head-detail GLB visible; phoneme morphs unavailable":"procedural fallback")};}
  };
  if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",init,{once:true});else init();
  window.addEventListener("load",init,{once:true});
})();

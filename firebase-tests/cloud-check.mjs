import {initializeApp,deleteApp} from 'firebase/app';
import {getAuth,createUserWithEmailAndPassword,signInWithEmailAndPassword,signOut} from 'firebase/auth';
import {getFirestore,doc,setDoc,getDoc,getDocs,collection,serverTimestamp,terminate} from 'firebase/firestore';
import {readFileSync,writeFileSync,existsSync} from 'node:fs';
import {randomBytes} from 'node:crypto';
const config={apiKey:'AIzaSyBavu_4cP8TWt_La35otb30C4Z0fc7iCQg',projectId:'inkagenda-113f8',appId:'1:851063994846:web:0b3b2e96a8a26edb54854f'};
if (!process.env.INKAGENDA_TEST_ACCOUNTS) throw Error('Define INKAGENDA_TEST_ACCOUNTS: ruta privada con las cuentas de ensayo.');
const path=process.env.INKAGENDA_TEST_ACCOUNTS;
let accounts=existsSync(path)?JSON.parse(readFileSync(path)):null;
if(!accounts){accounts=[0,1].map(i=>({email:`inkagenda.a4.${Date.now()}.${i}@example.com`,password:randomBytes(20).toString('base64url')}));writeFileSync(path,JSON.stringify(accounts),{mode:0o600});}
const apps=[0,1].map(i=>initializeApp(config,'cloud-check-'+i));
const auths=apps.map(getAuth),dbs=apps.map(app=>getFirestore(app));let results=[];
try {
 for(let i=0;i<2;i++) { let a=accounts[i]; const result=a.uid?await signInWithEmailAndPassword(auths[i],a.email,a.password):await createUserWithEmailAndPassword(auths[i],a.email,a.password);a.uid=result.user.uid;writeFileSync(path,JSON.stringify(accounts),{mode:0o600}); }
 const uid=accounts[0].uid,id='prueba-reglas-a4';
 const data={id,titulo:'Validar cuenta privada',descripcion:null,categoria:'diseno',prioridad:'ALTA',estado:'PENDIENTE',fecha:Date.now(),eliminado:false,operacion:'op-a4',actualizadoEn:serverTimestamp()};
 await setDoc(doc(dbs[0],`users/${uid}/reminders/${id}`),data);results.push({prueba:'Propietario crea documento',resultado:'OK'});
 if(!(await getDoc(doc(dbs[0],`users/${uid}/reminders/${id}`))).exists()) throw Error('No persiste');results.push({prueba:'Propietario lee documento',resultado:'OK'});
 for(const [name,operation] of [['Lectura cruzada',()=>getDoc(doc(dbs[1],`users/${uid}/reminders/${id}`))],['Escritura cruzada',()=>setDoc(doc(dbs[1],`users/${uid}/reminders/${id}`),data)],['Consulta cruzada',()=>getDocs(collection(dbs[1],`users/${uid}/reminders`))]]) {
  try {await operation();throw Error(name+' permitido');}catch(e){if(e.code!=='permission-denied')throw e;results.push({prueba:name,resultado:'DENEGADO correctamente'});}
 }
 await signOut(auths[1]);try {await getDoc(doc(dbs[1],`users/${uid}/reminders/${id}`));throw Error('Anónimo permitido');}catch(e){if(e.code!=='permission-denied')throw e;results.push({prueba:'Lectura sin sesión',resultado:'DENEGADO correctamente'});}
 await setDoc(doc(dbs[0],`users/${uid}/reminders/${id}`),{...data,eliminado:true,actualizadoEn:serverTimestamp()});
 const output={proyecto:config.projectId,fecha:new Date().toISOString(),cuentas:accounts.map(({email,uid})=>({email,uid})),pruebas:results};
 writeFileSync(process.env.INKAGENDA_TEST_OUTPUT || 'cloud-results.json',JSON.stringify(output,null,2));console.log(JSON.stringify(output,null,2));
}finally{for(let i=0;i<2;i++){await terminate(dbs[i]);await deleteApp(apps[i]);}}

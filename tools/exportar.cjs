'use strict';
const fs = require('node:fs');
const path = require('node:path');
const recursos = path.join(__dirname, '../src/main/resources');
const origen = path.join(recursos, 'static');
const destino = path.join(__dirname, '../dist');
const datos = JSON.parse(fs.readFileSync(path.join(recursos,'cartelera.json'),'utf8'));
const csp = "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'none'; form-action 'none'; base-uri 'none'";
const html = fs.readFileSync(path.join(origen,'index.html'),'utf8')
  .replace('<head>', '<head>\n  <meta http-equiv="Content-Security-Policy" content="' + csp + '">')
  .replace('src="gestion.js"', 'src="datos.js"');
if (!html.includes('src="datos.js"') || !html.includes(csp)) throw new Error('Revisar la plantilla.');

fs.mkdirSync(path.join(destino,'arte'), {recursive:true});
for (const archivo of ['sala.css','sala.js','arte/sala.svg',
  'arte/salitre.jpg','arte/senal.jpg','arte/azul.jpg','arte/pulso.jpg','arte/valle.jpg','arte/marea.jpg']) {
  fs.copyFileSync(path.join(origen,archivo),path.join(destino,archivo));
}
fs.writeFileSync(path.join(destino,'datos.js'), 'globalThis.SALA_DEMO = ' + JSON.stringify(datos) + ';\n');
fs.writeFileSync(path.join(destino,'index.html'), html);
console.log('Sala 7 · Demo estática en dist/ con ' + datos.peliculas.length + ' películas.');

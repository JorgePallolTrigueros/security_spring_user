'use strict';

const $ = selector => document.querySelector(selector);
const muestra = globalThis.SALA_DEMO;
const dialogo = $('#dialogo');
const favoritas = new Set();
const porPagina = 12;
let peliculas = [], actores = [], sesion = {};
let destacada = 0, pagina = 1, soloLista = false, reloj;

function el(tag, texto = '', clase = '') {
  const nodo = document.createElement(tag);
  nodo.textContent = texto;
  if (clase) nodo.className = clase;
  return nodo;
}
function boton(texto, accion, clase) {
  const b = el('button', texto, clase);
  b.type = 'button';
  b.addEventListener('click', accion);
  return b;
}
function campo(titulo, name, tipo='text', valor='', atributos={}) {
  const label = el('label', titulo);
  const control = el(tipo === 'textarea' ? tipo : 'input');
  if (tipo !== 'textarea') control.type = tipo;
  Object.assign(control, {name, value: valor ?? ''}, atributos);
  label.append(control);
  return label;
}
function foto(src, clase, alt='') {
  const imagen = el('img', '', clase);
  imagen.alt = alt;
  imagen.src = src ? (muestra ? src.replace(/^\//, '') : src) : 'arte/sala.svg';
  return imagen;
}
function aviso(texto) {
  clearTimeout(reloj);
  $('#mensaje').textContent = texto;
  reloj = setTimeout(() => $('#mensaje').textContent = '', 3500);
}
function cerrar() { dialogo.close(); }
function modal(titulo, ...contenido) {
  $('#nombre-modal').textContent = titulo;
  $('#contenido').replaceChildren(...contenido);
  if (!dialogo.open) dialogo.showModal();
  dialogo.scrollTop = 0;
  $('.cerrar').focus({preventScroll:true});
}
$('.cerrar').onclick = cerrar;
dialogo.onclick = evento => {
  const r = dialogo.getBoundingClientRect();
  if (evento.target === dialogo && (evento.clientX < r.left || evento.clientX > r.right ||
      evento.clientY < r.top || evento.clientY > r.bottom)) cerrar();
};

async function api(ruta, method = 'GET', dato) {
  if (muestra) throw new Error('Esta copia funciona sin servidor.');
  const headers = {Accept:'application/json'};
  let body = dato;
  if (method !== 'GET') {
    headers['X-CSRF-TOKEN'] = sesion.csrf;
    if (dato && !(dato instanceof FormData || dato instanceof URLSearchParams)) {
      headers['Content-Type'] = 'application/json';
      body = JSON.stringify(dato);
    }
  }
  const resp = await fetch('/api' + ruta, {
    method, headers, body, credentials:'same-origin', cache:'no-store',
    redirect:'error', signal:AbortSignal.timeout(20000)
  });
  const datos = await resp.json().catch(() => null);
  if (!resp.ok) {
    if (resp.status === 401 || resp.status === 403) {
      const actual = await fetch('/api/sesion', {cache:'no-store'}).then(r => r.json());
      if (sesion.usuario !== actual.usuario || sesion.admin !== actual.admin) {
        location.reload();
        throw new Error('Tu sesión ha cambiado.');
      }
      sesion.csrf = actual.csrf;
    }
    throw new Error(datos?.error || 'No se pudo completar la operación.');
  }
  return datos;
}
async function actualizar() {
  const previa = sesion.usuario;
  if (muestra) {
    ({peliculas, actores} = muestra);
    sesion = {usuario:'visitante', admin:false, demo:true};
  } else {
    sesion = await api('/sesion');
    [peliculas, actores] = await Promise.all([api('/peliculas'), api('/actores')]);
  }
  if (previa !== sesion.usuario) favoritas.clear();
  $('#perfil').hidden = !!muestra;
  $('#perfil').textContent = sesion.usuario || 'Entrar';
  $('#administrar').hidden = !sesion.admin;
  $('#volver').hidden = !muestra;
  $('#aviso').textContent = muestra ? 'Demo · Tu lista y tus críticas se borran al recargar.'
    : sesion.demo ? 'Demo local · Datos ficticios y temporales' : 'Cineclub';
  const genero = $('#genero').value;
  const opciones = [...new Set(visibles().map(p => p.genero))].sort((a,b) => a.localeCompare(b,'es'));
  $('#genero').replaceChildren(new Option('Todos los géneros',''), ...opciones.map(g => new Option(g,g)));
  if (opciones.includes(genero)) $('#genero').value = genero;
  const disponibles = new Set(visibles().map(p => p.id));
  for (const id of favoritas) if (!disponibles.has(id)) favoritas.delete(id);
  portada(0);
  pintar();
  return {peliculas, actores, sesion};
}
function visibles() { return peliculas.filter(p => p.activa); }
function normalizar(s) { return s.toLowerCase().normalize('NFD').replace(/\p{M}/gu,''); }
function duracion(p) { return Math.floor(p.duracion / 60) + ' h ' + String(p.duracion % 60).padStart(2,'0') + ' min'; }
function media(p) {
  const notas = p.criticas.map(c => c.nota);
  return notas.length ? '★ ' + (notas.reduce((a,b) => a+b, 0) / notas.length).toFixed(1).replace('.',',') : 'Sin valorar';
}
function datosPelicula(p) {
  const meta = el('p','','meta');
  meta.append(el('span',media(p),'nota'), el('span',p.anio), el('span',p.genero), el('span',duracion(p)));
  return meta;
}
function guardar(p) {
  const b = boton('', () => {
    if (favoritas.has(p.id)) favoritas.delete(p.id); else favoritas.add(p.id);
    for (const otro of document.querySelectorAll('[data-lista]')) {
      if (otro.dataset.lista === String(p.id)) rotular(otro);
    }
    $('#cuenta').textContent = favoritas.size || '';
    if (soloLista) pintar();
  }, 'guardar');
  b.dataset.lista = p.id;
  function rotular(control) {
    const dentro = favoritas.has(p.id);
    control.setAttribute('aria-pressed',String(dentro));
    control.setAttribute('aria-label',(dentro ? 'Quitar de mi lista ' : 'Añadir a mi lista ') + p.titulo);
    control.textContent = dentro ? '✓ En mi lista' : '＋ Mi lista';
  }
  rotular(b);
  return b;
}
function portada(paso) {
  const cartelera = visibles();
  const total = cartelera.length;
  $('.escenario').hidden = !total || soloLista;
  if (!total || soloLista) return;
  destacada = (destacada + paso + total) % total;
  const p = cartelera[destacada];
  const acciones = el('div','','fila');
  acciones.append(boton('Ver ficha  ↗', () => ficha(p), 'primario'), guardar(p));
  $('#fondo').replaceChildren(foto(p.imagen));
  $('#portada').replaceChildren(el('p','Selección del cineclub','etiqueta'),
    el('h1',p.titulo), datosPelicula(p), el('p',p.sinopsis,'sinopsis'), acciones);
  $('.mandos').hidden = total === 1;
  $('#paso').textContent = [destacada+1,total].map(n => String(n).padStart(2,'0')).join('  /  ');
}
function pintar() {
  const texto = normalizar($('#buscar').value.trim());
  const genero = $('#genero').value;
  const lista = visibles().filter(p => (!soloLista || favoritas.has(p.id)) && (!genero || genero === p.genero) &&
    normalizar([p.titulo, p.direccion, ...p.reparto.map(r => r.nombre)].join(' ')).includes(texto));
  $('#titulo').textContent = soloLista ? 'Mi lista' : 'En cartelera';
  $('#cuenta').textContent = favoritas.size || '';
  $('#inicio').setAttribute('aria-pressed',String(!soloLista));
  $('#guardadas').setAttribute('aria-pressed',String(soloLista));
  $('#estado').textContent = lista.length ? (texto || genero ? lista.length + (lista.length === 1 ? ' película' : ' películas') : '')
    : texto || genero ? 'No hay coincidencias. Prueba otro filtro.'
    : soloLista ? 'Guarda películas desde la cartelera para verlas aquí durante esta visita.' : 'La cartelera está vacía.';
  const total = Math.ceil(lista.length / porPagina);
  pagina = Math.max(1, Math.min(total,pagina));
  $('#peliculas').replaceChildren(...lista.slice((pagina-1)*porPagina,pagina*porPagina).map(p => {
    const cartel = boton('', () => ficha(p), 'cartel');
    cartel.setAttribute('aria-label','Ver ficha de ' + p.titulo);
    const portada = el('span','','poster');
    const imagen = foto(p.imagen);
    imagen.loading = 'lazy';
    portada.append(imagen, el('strong',p.titulo));
    cartel.append(portada, el('span',p.genero + ' · ' + p.anio,'sutil'));
    return cartel;
  }));
  function ir(paso) {
    pagina += paso;
    pintar();
    $('#cartelera').scrollIntoView();
  }
  $('#paginas').replaceChildren();
  if (total > 1) {
    const antes = boton('← Anterior', () => ir(-1));
    const despues = boton('Siguiente →', () => ir(1));
    antes.disabled = pagina === 1;
    despues.disabled = pagina === total;
    $('#paginas').append(antes, el('span',pagina + ' / ' + total), despues);
  }
}
function seccion(lista) {
  soloLista = lista;
  $('#genero').value = $('#buscar').value = '';
  pagina = 1;
  portada(0);
  pintar();
}
$('#atras').onclick = () => portada(-1);
$('#adelante').onclick = () => portada(1);
$('#buscar').oninput = $('#genero').onchange = () => { pagina = 1; pintar(); };
$('#inicio').onclick = () => seccion(false);
$('#guardadas').onclick = () => seccion(true);

function fila(...nodos) {
  const contenedor = el('div','','fila');
  contenedor.append(...nodos);
  return contenedor;
}
function persona(a, papel='') {
  const b = boton('', () => actor(a.id), 'persona');
  b.append(foto(a.imagen, 'retrato'), el('span',a.nombre));
  if (papel) b.append(el('small',papel,'sutil'));
  return b;
}
function reparto() {
  const lista = el('div','','personas');
  lista.append(...actores.map(a => persona(a)));
  modal('Reparto', actores.length ? lista : el('p','Todavía no hay intérpretes.'));
}
function actor(id) {
  const a = actores.find(a => a.id === id);
  if (!a) return aviso('Este intérprete ya no está disponible.');
  const papeles = visibles().flatMap(p => p.reparto.filter(r => r.id === id).map(r =>
    boton(p.titulo + ' · ' + r.personaje, () => ficha(p))));
  modal(a.nombre, ...(a.imagen ? [foto(a.imagen,'fotograma')] : []),
    el('p',a.biografia), fila(...papeles), boton('← Todo el reparto', reparto));
}
$('#reparto').onclick = reparto;

function formulario(texto, tarea, ...campos) {
  const form = el('form');
  const error = el('p');
  error.setAttribute('role','alert');
  const enviar = el('button', texto,'primario');
  enviar.type = 'submit';
  form.append(...campos, error, enviar);
  form.onsubmit = async evento => {
    evento.preventDefault();
    if (enviar.disabled) return;
    error.textContent = '';
    enviar.disabled = true;
    try {
      await tarea(Object.fromEntries(new FormData(form)), evento.submitter?.value);
    } catch (e) {
      error.textContent = e.message;
    } finally { enviar.disabled = false; }
  };
  return form;
}

function editorCritica(p) {
  if (!sesion.usuario) return boton('Entrar para escribir una crítica', () => acceso(false, p), 'primario');
  const propia = p.criticas.find(c => c.usuario === sesion.usuario);
  const nota = el('label','Tu valoración');
  const puntos = el('select');
  puntos.name = 'nota';
  for (let n=5; n>=1; n--) puntos.add(new Option('★'.repeat(n) + '  ' + n + '/5', n));
  puntos.value = propia?.nota ?? 5;
  nota.append(puntos);
  const form = formulario(propia ? 'Actualizar crítica' : 'Guardar crítica', async (datos, accion) => {
    const borrar = accion === 'borrar';
    if (borrar && !confirm('¿Borrar tu crítica de «' + p.titulo + '»?')) return;
    const critica = {nota:Number(datos.nota), texto:datos.texto.trim()};
    if (!borrar && !critica.texto) throw new Error('Escribe tu crítica.');
    if (muestra) {
      p.criticas = p.criticas.filter(c => c !== propia);
      if (!borrar) p.criticas.push({...critica, usuario:sesion.usuario});
    } else {
      await api('/peliculas/' + p.id + '/critica', borrar ? 'DELETE' : 'PUT', borrar ? undefined : critica);
    }
    await actualizar();
    if (dialogo.open && form.isConnected) {
      ficha(peliculas.find(f => f.id === p.id));
      $('#criticas')?.scrollIntoView({block:'start'});
    }
    aviso(borrar ? 'Crítica borrada' : 'Crítica guardada');
  }, nota, campo('Tu crítica', 'texto', 'textarea', propia?.texto, {required:true, maxLength:1000, rows:3}));
  if (propia) {
    const borrar = el('button', 'Borrar crítica', 'peligro');
    borrar.type = 'submit';
    borrar.value = 'borrar';
    borrar.formNoValidate = true;
    form.append(borrar);
  }
  if (muestra) form.append(el('p','Solo tú puedes verla. Se borra al recargar la demo.','sutil'));
  return form;
}

function ficha(p) {
  if (!p) {
    cerrar();
    return aviso('Esta película ya no está disponible.');
  }
  const nodos = [foto(p.imagen,'fotograma'), datosPelicula(p), el('p',p.sinopsis),
    fila(el('p','Dirección · ' + p.direccion), guardar(p))];
  const papeles = p.reparto.flatMap(r => {
    const a = actores.find(a => a.id === r.id);
    return a ? [persona(a,r.personaje)] : [];
  });
  if (papeles.length) {
    const lista = el('div','','personas');
    lista.append(...papeles);
    nodos.push(el('h3','Reparto'), lista);
  }
  if (p.galeria.length) {
    const galeria = el('details');
    galeria.append(el('summary','Galería de imágenes (' + p.galeria.length + ')'));
    for (const [i,f] of p.galeria.entries()) {
      const imagen = foto(f.url,'fotograma',p.titulo + ' · Imagen ' + (i+1));
      imagen.loading = 'lazy';
      galeria.append(imagen);
    }
    nodos.push(galeria);
  }
  const titulo = el('h3','Críticas (' + p.criticas.length + ')');
  titulo.id = 'criticas';
  nodos.push(titulo);
  for (const c of p.criticas) {
    const critica = el('article');
    critica.append(fila(el('strong',c.usuario), el('span','★'.repeat(c.nota),'nota')), el('p',c.texto));
    nodos.push(critica);
  }
  modal(p.titulo, ...nodos, editorCritica(p));
}

function nombre(valor) {
  return campo('Nombre','nombre','text',valor,{required:true,minLength:2,maxLength:50,autocomplete:'name'});
}
function correo(valor) {
  return campo('Correo','correo','email',valor,{required:true,maxLength:50,autocomplete:'email'});
}
function clave(nueva, required=true) {
  return campo(nueva ? 'Nueva contraseña (12 caracteres como mínimo)' : 'Contraseña', nueva ? 'clave' : 'actual',
    'password','',{required,minLength:nueva ? 12 : 1,maxLength:128,autocomplete:nueva ? 'new-password' : 'current-password'});
}
function acceso(alta=false, volver) {
  async function entrar(demo, datos) {
    if (demo) {
      await api('/demo','POST',new URLSearchParams({usuario:demo}));
    } else {
      if (alta) await api('/registro','POST',datos);
      await api('/login','POST',new URLSearchParams({username:datos.usuario,password:datos.clave || datos.actual}));
    }
    await actualizar();
    if (volver) ficha(peliculas.find(p => p.id === volver.id)); else cerrar();
    aviso('Sesión iniciada');
  }
  const usuario = campo('Usuario','usuario','text','',{
    required:true, minLength:3, maxLength:32, autocomplete:'username',
    pattern:'[a-zA-Z0-9._\\-]{3,32}', title:'Usa letras sin tilde, números, punto, guion o guion bajo.'
  });
  const form = formulario(alta ? 'Crear cuenta' : 'Entrar', datos => entrar(null,datos), usuario,
    ...(alta ? [nombre(),correo()] : []), clave(alta));
  form.append(boton(alta ? 'Ya tengo cuenta' : 'Crear cuenta', () => acceso(!alta,volver)));
  const nodos = [];
  if (sesion.demo) {
    nodos.push(el('p','Demo local con datos temporales. Utiliza datos ficticios.','sutil'));
    if (!alta) {
      const accesos = formulario('Entrar como espectador', (_,rol) => entrar(rol || 'luna'));
      const admin = el('button','Entrar como administrador');
      admin.type = 'submit';
      admin.value = 'proyeccion';
      accesos.append(admin);
      nodos.push(accesos, el('h3','Acceso con cuenta'));
    }
  }
  modal(alta ? 'Crear cuenta' : 'Entrar en Sala 7', ...nodos, form);
}
async function perfil() {
  const salir = formulario('Cerrar sesión', async () => {
    await api('/logout','POST');
    await actualizar();
    cerrar();
    seccion(false);
    aviso('Sesión cerrada');
  });
  if (sesion.demo && ['luna','proyeccion'].includes(sesion.usuario)) {
    return modal(sesion.usuario,el('p','Esta cuenta de demostración es compartida. Crea una cuenta para probar la edición del perfil.'),salir);
  }
  const actual = await api('/perfil');
  const form = formulario('Guardar cambios', async datos => {
    await api('/perfil','PUT',datos);
    await actualizar();
    cerrar();
    aviso(sesion.usuario ? 'Perfil actualizado' : 'Perfil actualizado. Vuelve a entrar.');
  }, nombre(actual.nombre), correo(actual.correo),
    campo('Dirección (opcional)','direccion','text',actual.direccion,{maxLength:250}),
    el('p','Para cambiar el correo o la contraseña, introduce tu contraseña actual.','sutil'),
    clave(false,false),clave(true,false));
  modal('Perfil de ' + actual.usuario,form,salir);
}
$('#perfil').onclick = () => sesion.usuario ? perfil().catch(e => aviso(e.message)) : acceso();
$('#administrar').onclick = () => {
  if (sesion.admin && !muestra) gestionar({peliculas, actores, sesion, api, modal, cerrar, actualizar, aviso, el, boton, campo});
};

actualizar().then(() => {
  const ruta = location.hash.slice(1);
  if (ruta === 'reparto') reparto();
  else if (ruta === 'cartelera' || ruta === 'sala') document.getElementById(ruta).scrollIntoView();
  else if (/^pelicula-\d+$/.test(ruta)) ficha(visibles().find(p => p.id === Number(ruta.slice(9))));
  else if (/^actor-\d+$/.test(ruta)) actor(Number(ruta.slice(6)));
  else if (!muestra && !sesion.usuario && ['acceso','registro'].includes(ruta)) acceso(ruta === 'registro');
}).catch(() => {
  $('#estado').replaceChildren('No se pudo cargar la cartelera. ', boton('Reintentar', () => location.reload()));
});

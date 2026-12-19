function gestionar(ui) {
  'use strict';
  const { api, modal, cerrar, actualizar, aviso, el, boton, campo } = ui;
  let { peliculas, actores, sesion } = ui;
  if (!sesion?.admin) return;

  let panel, alerta, ocupado = false;
  function grupo(clase, ...nodos) {
    const div = el('div', '', clase);
    div.append(...nodos);
    return div;
  }

  function mostrar(titulo, ...nodos) {
    alerta = el('p');
    alerta.setAttribute('role', 'alert');
    alerta.hidden = true;
    panel = grupo('', alerta, ...nodos);
    modal(titulo, panel);
  }

  function abierto() {
    return panel.isConnected && panel.closest('dialog')?.open;
  }

  async function ejecutar(tarea) {
    if (ocupado) return;
    ocupado = true;
    alerta.hidden = true;
    const botones = panel.querySelectorAll('button:enabled');
    botones.forEach(b => b.disabled = true);
    try {
      await tarea();
    } catch (error) {
      alerta.textContent = error.message || 'No se pudo completar la operación.';
      alerta.hidden = false;
      alerta.scrollIntoView({ block: 'nearest' });
    } finally {
      botones.forEach(b => b.disabled = false);
      ocupado = false;
    }
  }

  async function refrescar(vista, texto) {
    ({ peliculas, actores, sesion } = await actualizar());
    if (!abierto()) return;
    if (!sesion?.admin) return cerrar();
    await vista();
    aviso(texto);
  }

  function enviar(form, texto, tarea) {
    const guardar = el('button', texto, 'primario');
    guardar.type = 'submit';
    form.append(guardar);
    form.onsubmit = evento => {
      evento.preventDefault();
      ejecutar(tarea);
    };
  }

  function borrar(texto, pregunta, ruta, vista) {
    return boton(texto, () => {
      if (!confirm(pregunta)) return;
      ejecutar(async () => {
        await api(ruta, 'DELETE');
        await refrescar(vista, 'Cambios guardados.');
      });
    }, 'peligro');
  }

  function secciones(actual) {
    const opciones = [
      ['Películas', () => listado(true)],
      ['Actores', () => listado(false)],
      ['Usuarios', () => ejecutar(usuarios)]
    ];
    return grupo('fila', ...opciones.map(([texto, abrir]) => {
      const b = boton(texto, abrir, texto === actual ? 'primario' : '');
      b.setAttribute('aria-pressed', String(texto === actual));
      return b;
    }));
  }

  function mini(url, alt = '') {
    const imagen = el('img', '', 'mini');
    imagen.alt = alt;
    if (/^\/(arte\/[a-z0-9-]+\.jpg|api\/imagenes\/[1-9]\d*)$/.test(url)) imagen.src = url;
    return imagen;
  }

  function listado(cine) {
    const tipo = cine ? 'Películas' : 'Actores';
    const filas = el('div');
    for (const ficha of cine ? peliculas : actores) {
      const titulo = cine ? ficha.titulo : ficha.nombre;
      const info = grupo('fila', el('strong', titulo));
      if (ficha.imagen) info.prepend(mini(ficha.imagen));
      if (cine) info.append(el('span', ficha.activa ? String(ficha.anio) : 'Oculta', 'sutil'));
      const acciones = grupo('fila', boton('Editar', () => editar(cine, ficha)));
      if (cine) acciones.append(boton('Galería (' + ficha.galeria.length + ')', () => galeria(ficha.id)));
      const efecto = cine ? ' Se eliminarán también sus críticas y su galería.' : '';
      const ruta = (cine ? '/peliculas/' : '/actores/') + ficha.id;
      acciones.append(borrar('Borrar', '¿Borrar «' + titulo + '»?' + efecto, ruta, () => listado(cine)));
      filas.append(grupo('linea', info, acciones));
    }
    const nuevo = boton(cine ? 'Nueva película' : 'Nuevo intérprete', () => editar(cine), 'primario');
    mostrar('Administrar', secciones(tipo), grupo('linea', el('h3', tipo), nuevo), filas);
  }

  function imagen(form, actual = '', opcional = false) {
    const etiqueta = el('label', 'Imagen del catálogo');
    const selector = el('select');
    selector.append(new Option(opcional ? 'Sin imagen' : 'Elige una imagen o sube un archivo', ''));
    const opciones = new Map();
    for (const p of peliculas) {
      if (p.imagen) opciones.set(p.imagen, p.titulo);
      p.galeria.forEach((foto, i) => opciones.set(foto.url, p.titulo + ' · Foto ' + (i + 1)));
    }
    for (const actor of actores) if (actor.imagen) opciones.set(actor.imagen, actor.nombre);
    for (const [url, texto] of opciones) selector.append(new Option(texto, url));
    selector.value = actual || '';
    etiqueta.append(selector);
    const fichero = campo('Subir JPEG o PNG (máx. 3 MB)', 'archivo', 'file', '', { accept: 'image/jpeg,image/png' });
    const archivo = fichero.querySelector('input');
    const vista = grupo('fila');
    function previsualizar() {
      vista.replaceChildren();
      if (selector.value) vista.append(mini(selector.value, 'Imagen seleccionada'));
      selector.required = !opcional && !archivo.files.length;
    }
    selector.onchange = () => { archivo.value = ''; previsualizar(); };
    archivo.onchange = () => {
      if (archivo.files.length) selector.value = '';
      previsualizar();
    };
    previsualizar();
    form.append(grupo('campos', etiqueta, fichero), vista);
    return async () => {
      const foto = archivo.files[0];
      if (!foto) return selector.value;
      if (foto.size > 3 * 1024 * 1024) throw new Error('Selecciona una imagen de hasta 3 MB.');
      const envio = new FormData();
      envio.append('archivo', foto);
      const { url } = await api('/imagenes', 'POST', envio);
      // Si falla el guardado posterior, reutiliza la imagen en el siguiente intento.
      selector.append(new Option('Imagen subida', url));
      selector.value = url;
      archivo.value = '';
      previsualizar();
      return url;
    };
  }

  function reparto(form, papeles) {
    const filas = el('div');
    function agregar(papel) {
      const etiqueta = el('label', 'Intérprete');
      const lista = el('select');
      lista.required = true;
      lista.append(new Option('Selecciona un intérprete', ''));
      for (const actor of actores) lista.append(new Option(actor.nombre, String(actor.id)));
      if (papel) lista.value = String(papel.id);
      etiqueta.append(lista);
      const nombre = campo('Personaje', 'personaje', 'text', papel?.personaje || '', { required: true, maxLength: 100 });
      const fila = grupo('linea', grupo('campos', etiqueta, nombre), boton('Quitar', () => fila.remove()));
      filas.append(fila);
      if (!papel) lista.focus();
    }
    papeles.forEach(agregar);
    const anadir = boton('Añadir intérprete', () => {
      if (filas.childElementCount < 50) agregar();
      else aviso('El reparto admite hasta 50 intérpretes.');
    });
    form.append(grupo('linea', el('h3', 'Reparto'), actores.length ? anadir : el('span', 'Crea primero un intérprete.', 'sutil')), filas);
    return () => {
      const datos = Array.from(filas.children, fila => ({
        id: Number(fila.querySelector('select').value),
        personaje: fila.querySelector('input').value.trim()
      }));
      if (new Set(datos.map(d => d.id)).size !== datos.length) throw new Error('Hay un intérprete repetido en el reparto.');
      return datos;
    };
  }

  function editar(cine, ficha = {}) {
    const volver = () => listado(cine);
    const form = el('form');
    const texto = (titulo, clave, maxLength = 120, tipo = 'text') =>
      campo(titulo, clave, tipo, ficha[clave] || '', { required: clave !== 'biografia', maxLength });
    const numero = (titulo, clave, min, max) => campo(titulo, clave, 'number', ficha[clave] ?? '', { min, max, required: true });
    const activa = el('input');
    activa.type = 'checkbox';
    activa.checked = ficha.activa ?? true;
    if (cine) {
      const visible = el('label', '', 'fila');
      visible.append(activa, 'Visible en el catálogo');
      form.append(grupo('campos', texto('Título', 'titulo'), texto('Género', 'genero', 60),
        numero('Año', 'anio', 1888, 2100), numero('Duración en minutos', 'duracion', 1, 1000),
        texto('Dirección', 'direccion'), visible), texto('Sinopsis', 'sinopsis', 2000, 'textarea'));
    } else {
      form.append(texto('Nombre', 'nombre'), texto('Biografía', 'biografia', 2000, 'textarea'));
    }
    const url = imagen(form, ficha.imagen, !cine);
    const papeles = cine && reparto(form, ficha.reparto || []);
    enviar(form, 'Guardar', async () => {
      const valor = clave => form.elements.namedItem(clave).value.trim();
      const datos = cine ? {
        titulo: valor('titulo'), genero: valor('genero'), sinopsis: valor('sinopsis'),
        anio: Number(valor('anio')), duracion: Number(valor('duracion')), direccion: valor('direccion'),
        activa: activa.checked, reparto: papeles()
      } : { nombre: valor('nombre'), biografia: valor('biografia') };
      datos.imagen = await url();
      const ruta = cine ? '/peliculas' : '/actores';
      await api(ruta + (ficha.id ? '/' + ficha.id : ''), ficha.id ? 'PUT' : 'POST', datos);
      await refrescar(volver, 'Ficha guardada.');
    });
    mostrar((ficha.id ? 'Editar ' : 'Crear ') + (cine ? 'película' : 'intérprete'), boton('Volver', volver), form);
  }

  function galeria(id) {
    const pelicula = peliculas.find(p => p.id === id);
    if (!pelicula) return listado(true);
    const ruta = '/peliculas/' + id + '/galeria';
    const volver = () => galeria(id);
    const contenido = grupo('fila', boton('Volver', () => listado(true)), el('span', pelicula.galeria.length + ' de 24 fotos', 'sutil'));
    const form = el('form');
    if (pelicula.galeria.length < 24) {
      const url = imagen(form);
      enviar(form, 'Añadir foto', async () => {
        await api(ruta, 'POST', { url: await url() });
        await refrescar(volver, 'Foto añadida.');
      });
    }
    const fotos = pelicula.galeria.map((foto, i) => grupo('linea', mini(foto.url, 'Foto ' + (i + 1)),
      borrar('Quitar', '¿Quitar esta foto de la galería?', ruta + '/' + foto.id, volver)));
    mostrar('Galería · ' + pelicula.titulo, contenido, form, ...fotos);
  }

  async function usuarios() {
    const cuentas = await api('/usuarios');
    if (!abierto()) return;
    const administradores = cuentas.filter(c => c.activo && c.admin);
    const filas = el('div');
    for (const c of cuentas) {
      const propia = c.usuario === sesion.usuario;
      const fila = grupo('linea', el('strong', '@' + c.usuario));
      if (propia || (c.activo && c.admin && administradores.length === 1)) {
        fila.append(el('span', propia ? 'Tu cuenta · Administración' : 'Último administrador activo', 'sutil'));
      } else {
        fila.append(el('span', (c.admin ? 'Administrador' : 'Usuario') + (c.activo ? ' · Activo' : ' · Inactivo'), 'sutil'));
        const ruta = '/usuarios/' + c.id;
        const cambiar = (texto, activo, admin) => boton(texto, () => {
          if (!confirm('¿' + texto + ' a @' + c.usuario + '?')) return;
          ejecutar(async () => {
            await api(ruta, 'PUT', { activo, admin });
            await refrescar(usuarios, 'Permisos actualizados.');
          });
        });
        fila.append(grupo('fila', cambiar(c.activo ? 'Desactivar' : 'Activar', !c.activo, c.admin),
          cambiar(c.admin ? 'Retirar permisos de administrador' : 'Dar permisos de administrador', c.activo, !c.admin),
          borrar('Borrar', '¿Borrar a @' + c.usuario + ' y sus críticas?', ruta, usuarios)));
      }
      filas.append(fila);
    }
    mostrar('Administrar', secciones('Usuarios'), el('h3', 'Usuarios'), filas);
  }

  listado(true);
}

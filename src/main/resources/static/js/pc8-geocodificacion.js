/* CiudadConecta PC8: dirección automática por coordenadas y referencia separada.
 * Funciona en /reportes/nuevo y /invitado/reportar.
 * El API de geocodificación lo sirve Spring; nunca se invoca Nominatim directamente.
 */
(() => {
    'use strict';
    const invitado = Boolean(document.getElementById('pc8-form-invitado'));
    const ciudadano = Boolean(document.getElementById('form-nuevo-reporte'));
    if (!invitado && !ciudadano) return;
    // El footer general podría cargar también este mismo módulo: evitar doble consulta.
    if (window.__pc8GeocodificacionActiva) return;
    window.__pc8GeocodificacionActiva = true;

    const lat = document.getElementById(invitado ? 'pc8-inv-lat' : 'latitud');
    const lon = document.getElementById(invitado ? 'pc8-inv-lon' : 'longitud');
    const direccion = document.getElementById(invitado ? 'pc8-inv-ubicacion' : 'ubicacion');
    const estado = document.getElementById('pc8-geocodificacion-estado');
    const reintentar = document.getElementById('pc8-geocodificacion-reintentar');
    const usar = document.getElementById('pc8-geocodificacion-usar');
    if (!lat || !lon || !direccion || !estado) return;

    let solicitud = null;
    let temporizador = null;
    let secuencia = 0;
    let revisionManual = 0;
    let asignandoAutomaticamente = false;
    let ultimaDireccionAutomatica = '';
    let ultimaPosicion = '';
    let direccionSugerida = '';

    function anunciar(mensaje) {
        estado.textContent = mensaje;
    }

    function escribirDireccion(valor) {
        asignandoAutomaticamente = true;
        direccion.value = valor;
        direccion.dispatchEvent(new Event('input', {bubbles: true}));
        direccion.dispatchEvent(new Event('change', {bubbles: true}));
        asignandoAutomaticamente = false;
        ultimaDireccionAutomatica = valor;
    }

    direccion.addEventListener('input', () => {
        if (!asignandoAutomaticamente) revisionManual++;
    });

    function punto() {
        if (!lat.value.trim() || !lon.value.trim()) return null;
        const a = Number(lat.value);
        const b = Number(lon.value);
        return Number.isFinite(a) && Number.isFinite(b) &&
            a >= -90 && a <= 90 && b >= -180 && b <= 180 ? [a, b] : null;
    }

    function fallo(mensaje) {
        anunciar(mensaje + ' Puedes escribir la dirección manualmente.');
        if (reintentar) reintentar.hidden = false;
    }

    async function consultarDireccion() {
        const coords = punto();
        if (!coords) {
            anunciar('Selecciona un punto del mapa para obtener la dirección.');
            return;
        }
        const clave = coords.map(c => c.toFixed(6)).join(',');
        const id = ++secuencia;
        solicitud?.abort();
        solicitud = new AbortController();
        direccionSugerida = '';
        if (usar) usar.hidden = true;
        if (reintentar) reintentar.hidden = true;

        // Si el usuario vuelve a colocar el pin, no conservamos una dirección
        // automática del punto anterior como si perteneciera al nuevo.
        if (clave !== ultimaPosicion &&
                ultimaDireccionAutomatica &&
                direccion.value.trim() === ultimaDireccionAutomatica) {
            escribirDireccion('');
        }
        ultimaPosicion = clave;
        const revisionAlComenzar = revisionManual;
        anunciar('Buscando la calle o avenida correspondiente al punto seleccionado…');

        try {
            const r = await fetch(
                '/api/geocodificacion/inversa?lat=' + encodeURIComponent(coords[0]) +
                '&lon=' + encodeURIComponent(coords[1]),
                {
                    credentials: 'same-origin',
                    headers: {Accept: 'application/json'},
                    signal: solicitud.signal
                }
            );
            if (id !== secuencia) return;
            if (!r.ok) {
                fallo(r.status === 429
                    ? 'Demasiadas consultas seguidas. Espera unos segundos y vuelve a intentarlo.'
                    : 'No se pudo encontrar una dirección automáticamente.');
                return;
            }
            const datos = await r.json();
            if (id !== secuencia) return;
            const actual = punto();
            if (!actual || actual.map(c => c.toFixed(6)).join(',') !== clave) return;
            const texto = typeof datos?.direccion === 'string' ? datos.direccion.trim() : '';
            if (!texto) {
                fallo('No se encontró una calle o avenida cercana.');
                return;
            }
            direccionSugerida = texto.slice(0, 260);
            // No borrar una corrección manual hecha mientras se consultaba.
            const puedeAsignarse = revisionManual === revisionAlComenzar &&
                (!direccion.value.trim() || direccion.value.trim() === ultimaDireccionAutomatica);
            if (puedeAsignarse) {
                escribirDireccion(direccionSugerida);
                anunciar('Dirección completada automáticamente. Revísala y corrígela si es necesario.');
            } else {
                if (usar) usar.hidden = false;
                anunciar('Dirección sugerida: ' + direccionSugerida +
                    '. Mantuvimos tu texto para no sobrescribirlo.');
            }
        } catch (error) {
            if (error.name === 'AbortError' || id !== secuencia) return;
            fallo('El servicio de direcciones no está disponible en este momento.');
        }
    }

    function programar() {
        if (temporizador) clearTimeout(temporizador);
        temporizador = setTimeout(consultarDireccion, 550);
    }

    document.addEventListener('pc8:ubicacion-seleccionada', programar);
    lat.addEventListener('change', programar);
    lon.addEventListener('change', programar);

    reintentar?.addEventListener('click', consultarDireccion);
    usar?.addEventListener('click', () => {
        if (!direccionSugerida) return;
        escribirDireccion(direccionSugerida);
        usar.hidden = true;
        anunciar('Dirección sugerida aplicada. Puedes modificarla si es necesario.');
    });

    // Si Spring devuelve el formulario por errores de validación, se respetan
    // los valores editados. Consultar solo si no hay dirección.
    if (punto() && !direccion.value.trim()) programar();
})();

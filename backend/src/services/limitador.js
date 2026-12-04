// SERVICIO: contadores en memoria con ventana fija, para frenar fuerza bruta y abuso.
// Es por proceso: sirve con una sola instancia del backend (el despliegue actual). Si algun dia
// hay varias instancias, el estado debe pasar a un almacen compartido (p. ej. Redis).
function crearLimitador({ max, ventanaMs, ahora = () => Date.now() }) {
  const registros = new Map(); // clave -> { cuenta, vence }

  function vigente(clave) {
    const r = registros.get(clave);
    if (!r) return null;
    if (r.vence <= ahora()) {
      registros.delete(clave);
      return null;
    }
    return r;
  }

  return {
    // Suma un evento. Devuelve { bloqueado, restantes, reintentarEnSeg }.
    registrar(clave) {
      const r = vigente(clave) || { cuenta: 0, vence: ahora() + ventanaMs };
      r.cuenta += 1;
      registros.set(clave, r);
      return estado(r, false);
    },
    // Consulta sin sumar: bloqueado si ya se alcanzo el tope (el siguiente evento no cabe).
    consultar(clave) {
      const r = vigente(clave);
      return r ? estado(r, true) : { bloqueado: false, restantes: max, reintentarEnSeg: 0 };
    },
    reiniciar(clave) {
      registros.delete(clave);
    },
    // Quita las ventanas vencidas (se llama de vez en cuando para no crecer sin limite).
    limpiar() {
      for (const clave of [...registros.keys()]) vigente(clave);
    },
    get tamano() {
      return registros.size;
    },
  };

  function estado(r, yaEnElTope) {
    const restantes = Math.max(0, max - r.cuenta);
    return {
      bloqueado: yaEnElTope ? r.cuenta >= max : r.cuenta > max,
      restantes,
      reintentarEnSeg: Math.max(1, Math.ceil((r.vence - ahora()) / 1000)),
    };
  }
}

module.exports = { crearLimitador };

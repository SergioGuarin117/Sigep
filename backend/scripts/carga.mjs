#!/usr/bin/env node
// PRUEBA DE CARGA de la API SIGEP (sin dependencias: usa fetch de Node 18+).
//
// Simula N operadores concurrentes (bucle cerrado: cada uno hace una peticion, espera la respuesta y
// sigue con la siguiente) repartidos entre los 5 roles y una mezcla realista de lecturas.
//
//   # El tope general por IP frena a un solo generador de carga: subelo SOLO para la prueba.
//   API_MAX_POR_MINUTO=1000000 REGISTRO_MAX_POR_HORA=1000 node index.js
//   node scripts/carga.mjs --url http://localhost:3000 --usuarios 20 --duracion 30
//
// Opciones (tambien como variables SIGEP_*): --url --usuarios --duracion(s) --calentamiento(s)
//   --umbral-p95(ms) --umbral-errores(%) --con-escritura --salida archivo.json --clave
// Sale con codigo 1 si se pasa algun umbral (sirve para CI/pruebas de regresion).
import { performance } from "node:perf_hooks";
import { writeFileSync } from "node:fs";

function leerArgs(argv) {
  const a = {};
  for (let i = 0; i < argv.length; i++) {
    if (!argv[i].startsWith("--")) continue;
    const k = argv[i].slice(2);
    const sig = argv[i + 1];
    if (sig === undefined || sig.startsWith("--")) a[k] = true;
    else { a[k] = sig; i++; }
  }
  return a;
}

export function percentil(ordenados, p) {
  if (!ordenados.length) return 0;
  const idx = Math.min(ordenados.length - 1, Math.max(0, Math.ceil((p / 100) * ordenados.length) - 1));
  return ordenados[idx];
}

export function resumir(muestras) {
  const ms = muestras.map((m) => m.ms).sort((x, y) => x - y);
  const suma = ms.reduce((s, v) => s + v, 0);
  return {
    peticiones: ms.length,
    media: ms.length ? suma / ms.length : 0,
    p50: percentil(ms, 50), p95: percentil(ms, 95), p99: percentil(ms, 99),
    max: ms.length ? ms[ms.length - 1] : 0,
  };
}

// Escenarios: peso relativo, rol que los ejecuta y funcion que arma la peticion.
const ESCENARIOS = [
  { nombre: "GET /api/pacientes", peso: 25, rol: "brigadista", ruta: () => "/api/pacientes?limite=20" },
  { nombre: "GET /api/grupos-familiares", peso: 10, rol: "admin_albergue", ruta: () => "/api/grupos-familiares?limite=20" },
  { nombre: "GET /api/albergues", peso: 10, rol: "brigadista", ruta: () => "/api/albergues" },
  { nombre: "GET /api/triage/pendientes", peso: 10, rol: "medico_triage", ruta: () => "/api/triage/pendientes?limite=20" },
  { nombre: "GET /api/alertas", peso: 8, rol: "coordinador_municipal", ruta: () => "/api/alertas" },
  { nombre: "GET /api/riesgo/albergues", peso: 8, rol: "coordinador_municipal", ruta: () => "/api/riesgo/albergues" },
  { nombre: "GET /api/matriz", peso: 6, rol: "director_ips", ruta: () => "/api/matriz" },
  { nombre: "GET /api/reportes/resumen", peso: 6, rol: "coordinador_municipal", ruta: () => "/api/reportes/resumen?dias=7" },
  { nombre: "GET /api/reportes/casos (csv)", peso: 2, rol: "admin_albergue", ruta: () => "/api/reportes/casos?formato=csv" },
  { nombre: "GET /api/auditoria", peso: 2, rol: "coordinador_municipal", ruta: () => "/api/auditoria?limite=20" },
  { nombre: "POST /api/auth/login", peso: 3, rol: null, login: true },
];
const ESCRITURA = [
  { nombre: "POST /api/pacientes", peso: 10, rol: "admin_albergue", escribe: true },
];

async function main() {
  const a = leerArgs(process.argv.slice(2));
  const URL_BASE = String(a.url || process.env.SIGEP_URL || "http://localhost:3000").replace(/\/+$/, "");
  const USUARIOS = Number(a.usuarios || process.env.SIGEP_USUARIOS || 20);
  const DURACION = Number(a.duracion || process.env.SIGEP_DURACION || 30) * 1000;
  const CALENTAMIENTO = Number(a.calentamiento || process.env.SIGEP_CALENTAMIENTO || 3) * 1000;
  const UMBRAL_P95 = Number(a["umbral-p95"] || process.env.SIGEP_UMBRAL_P95 || 800);
  const UMBRAL_ERRORES = Number(a["umbral-errores"] || process.env.SIGEP_UMBRAL_ERRORES || 1);
  const CLAVE = String(a.clave || process.env.SIGEP_CLAVE || "Sigep2026*");
  const escribir = Boolean(a["con-escritura"]);

  const CUENTAS = {
    brigadista: "brigadista@sigep.test", medico_triage: "medico@sigep.test", admin_albergue: "albergue@sigep.test",
    director_ips: "ips@sigep.test", coordinador_municipal: "coordinador@sigep.test",
  };
  const login = (correo, contrasena = CLAVE) => fetch(`${URL_BASE}/api/auth/login`, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ correo, contrasena }),
  });

  const tokens = {};
  let albergueAdmin = null;
  for (const [rol, correo] of Object.entries(CUENTAS)) {
    const r = await login(correo).catch((e) => { throw new Error(`No se pudo conectar a ${URL_BASE}: ${e.message}`); });
    if (r.status !== 200) throw new Error(`Login de ${rol} fallo (${r.status}). Hay datos de ejemplo cargados?`);
    const j = await r.json();
    tokens[rol] = j.token;
    if (rol === "admin_albergue") {
      const yo = await (await fetch(`${URL_BASE}/api/auth/yo`, { headers: { Authorization: `Bearer ${j.token}` } })).json();
      albergueAdmin = yo.usuario.albergue_id;
    }
  }

  const mezcla = [...ESCENARIOS, ...(escribir ? ESCRITURA : [])];
  const total = mezcla.reduce((s, e) => s + e.peso, 0);
  const elegir = () => { let x = Math.random() * total; for (const e of mezcla) { x -= e.peso; if (x < 0) return e; } return mezcla[0]; };

  const muestras = []; // { esc, ms, estado, ok }
  let fin = performance.now() + CALENTAMIENTO + DURACION;
  const inicioMedicion = performance.now() + CALENTAMIENTO;
  let serie = 0;

  async function ejecutar(e) {
    const t0 = performance.now();
    let estado = 0;
    try {
      let r;
      if (e.login) {
        r = await login(CUENTAS.brigadista);
      } else if (e.escribe) {
        serie++;
        r = await fetch(`${URL_BASE}/api/pacientes`, {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: `Bearer ${tokens[e.rol]}`, "Idempotency-Key": crypto.randomUUID() },
          body: JSON.stringify({ nombres: `CARGA-${serie}`, apellidos: "Prueba", albergue_id: albergueAdmin }),
        });
      } else {
        r = await fetch(URL_BASE + e.ruta(), { headers: { Authorization: `Bearer ${tokens[e.rol]}` } });
      }
      await r.arrayBuffer(); // se mide hasta recibir el cuerpo completo
      estado = r.status;
    } catch { estado = 0; }
    const ms = performance.now() - t0;
    if (t0 >= inicioMedicion) muestras.push({ esc: e.nombre, ms, estado, ok: estado >= 200 && estado < 300 });
  }

  console.log(`SIGEP carga: ${USUARIOS} usuarios, ${DURACION / 1000}s (+${CALENTAMIENTO / 1000}s de calentamiento) contra ${URL_BASE}${escribir ? " [con escritura: crea pacientes CARGA-n]" : ""}`);
  await Promise.all(Array.from({ length: USUARIOS }, async () => {
    while (performance.now() < fin) await ejecutar(elegir());
  }));

  const segundos = DURACION / 1000;
  const global = resumir(muestras);
  const fallos = muestras.filter((m) => !m.ok);
  const limitadas = muestras.filter((m) => m.estado === 429).length;
  const porcentajeError = muestras.length ? (fallos.length / muestras.length) * 100 : 100;

  const filas = [...new Set(muestras.map((m) => m.esc))].sort().map((n) => {
    const s = muestras.filter((m) => m.esc === n);
    return { escenario: n, ...resumir(s), errores: s.filter((m) => !m.ok).length };
  });
  const f = (x) => x.toFixed(1).padStart(8);
  console.log("\nescenario".padEnd(34) + "   n".padStart(7) + "  media".padStart(9) + "     p50".padStart(8) + "     p95".padStart(8) + "     p99".padStart(8) + "     max".padStart(8) + "  err");
  for (const r of filas) console.log(r.escenario.padEnd(34) + String(r.peticiones).padStart(7) + f(r.media) + f(r.p50) + f(r.p95) + f(r.p99) + f(r.max) + String(r.errores).padStart(5));
  console.log(`\nTOTAL: ${global.peticiones} peticiones en ${segundos}s = ${(global.peticiones / segundos).toFixed(1)} peticiones/s`);
  console.log(`latencia ms -> media ${global.media.toFixed(1)} · p50 ${global.p50.toFixed(1)} · p95 ${global.p95.toFixed(1)} · p99 ${global.p99.toFixed(1)} · max ${global.max.toFixed(1)}`);
  console.log(`errores: ${fallos.length} (${porcentajeError.toFixed(2)}%)${limitadas ? `  [${limitadas} fueron 429: sube API_MAX_POR_MINUTO en el servidor para esta prueba]` : ""}`);

  const resultado = {
    fecha: new Date().toISOString(), url: URL_BASE, usuarios: USUARIOS, duracion_s: segundos, con_escritura: escribir,
    peticiones_por_segundo: global.peticiones / segundos, global, errores: fallos.length, porcentaje_error: porcentajeError, escenarios: filas,
  };
  if (a.salida) { writeFileSync(String(a.salida), JSON.stringify(resultado, null, 2)); console.log(`Resultados guardados en ${a.salida}`); }

  const razones = [];
  if (global.p95 > UMBRAL_P95) razones.push(`p95 ${global.p95.toFixed(0)} ms > umbral ${UMBRAL_P95} ms`);
  if (porcentajeError > UMBRAL_ERRORES) razones.push(`errores ${porcentajeError.toFixed(2)}% > umbral ${UMBRAL_ERRORES}%`);
  if (razones.length) { console.log(`\nNO CUMPLE: ${razones.join("; ")}`); process.exit(1); }
  console.log(`\nCUMPLE: p95 <= ${UMBRAL_P95} ms y errores <= ${UMBRAL_ERRORES}%`);
}

import { fileURLToPath } from "node:url";
if (process.argv[1] === fileURLToPath(import.meta.url)) {
  main().catch((e) => { console.error(`Error: ${e.message}`); process.exit(2); });
}

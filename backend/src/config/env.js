require("dotenv").config();

module.exports = {
  PORT: Number(process.env.PORT) || 3000,
  JWT_SECRET: process.env.JWT_SECRET,
  JWT_EXPIRA_EN: "1h",
  // Cuantos proxies (balanceadores) hay delante del servidor, p. ej. 1 en Render. Con 0 no se confia en X-Forwarded-For.
  // Hace falta para que los limites de intentos y la auditoria vean la IP real y no la del proxy.
  TRUST_PROXY: Number(process.env.TRUST_PROXY) || 0,
  // Seguridad: tope de cuerpo JSON, intentos de login fallidos por cuenta, ventana de bloqueo,
  // registros por hora y por IP, y peticiones por minuto y por IP.
  CUERPO_MAX: process.env.CUERPO_MAX || "100kb",
  LOGIN_MAX_INTENTOS: Number(process.env.LOGIN_MAX_INTENTOS) || 10,
  LOGIN_MAX_INTENTOS_IP: Number(process.env.LOGIN_MAX_INTENTOS_IP) || (Number(process.env.LOGIN_MAX_INTENTOS) || 10) * 10,
  LOGIN_VENTANA_MIN: Number(process.env.LOGIN_VENTANA_MIN) || 15,
  REGISTRO_MAX_POR_HORA: Number(process.env.REGISTRO_MAX_POR_HORA) || 20,
  API_MAX_POR_MINUTO: Number(process.env.API_MAX_POR_MINUTO) || 1200,
  // Servicio de IA (FastAPI). Si no responde, el triage sigue funcionando solo con las reglas.
  AI_SERVICE_URL: (process.env.AI_SERVICE_URL || "http://localhost:8000").replace(/\/+$/, ""),
  AI_TIMEOUT_MS: Number(process.env.AI_TIMEOUT_MS) || 3000,
  AI_ACTIVO: process.env.AI_ACTIVO !== "false",
  // Deteccion de brotes: tarea periodica (0 = apagada), dias de linea base y de ventana, y radio de vecindad.
  ALERTAS_INTERVALO_MIN: process.env.ALERTAS_INTERVALO_MIN === undefined ? 15 : Number(process.env.ALERTAS_INTERVALO_MIN) || 0,
  ALERTAS_DIAS_BASE: Number(process.env.ALERTAS_DIAS_BASE) || 18,
  ALERTAS_DIAS_VENTANA: Number(process.env.ALERTAS_DIAS_VENTANA) || 3,
  ALERTAS_RADIO_KM: Number(process.env.ALERTAS_RADIO_KM) || 5,
  // Matriz de recursos: ventana (horas) de evaluaciones recientes que cuentan como demanda de camas.
  RECURSOS_HORAS_DEMANDA: Number(process.env.RECURSOS_HORAS_DEMANDA) || 48,
  // Zona horaria con la que se cuentan los "dias" de casos.
  ZONA_HORARIA: process.env.ZONA_HORARIA || "America/Bogota",
};

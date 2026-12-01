# Arquitectura MVC

El proyecto sigue el patron **Modelo - Vista - Controlador** tanto en el
backend como en la app Android.

## Backend (`backend/`)

```
backend/
├── index.js                 # arranca el servidor
└── src/
    ├── app.js               # configura Express y monta las rutas
    ├── config/              # db.js (PostgreSQL), env.js (puerto, JWT)
    ├── routes/              # URL -> controlador (index, auth, health)
    ├── controllers/         # logica de cada peticion
    ├── middlewares/         # verificarToken, permitirRoles, validaciones
    ├── constants/           # roles del sistema
    ├── models/              # consultas SQL (usuarioModel.js)
    ├── services/            # logica sin HTTP ni SQL (reglas de triage, semaforo IPS, riesgo, deteccion de brotes)
    └── views/               # forma JSON de las respuestas (usuarioView.js)
```

Flujo: `route -> controller -> model (SQL) -> view (JSON) -> respuesta`.

Al agregar una funcionalidad nueva (p. ej. pacientes) se crean, con el mismo
nombre: `models/pacienteModel.js`, `controllers/pacienteController.js`,
`routes/pacienteRoutes.js` (y se monta en `routes/index.js`).

## App Android (`android/app/src/main/java/com/example/sigep/`)

```
sigep/
├── MainActivity.kt          # punto de entrada (AndroidManifest) y AplicacionSIGEP
├── model/                   # datos y acceso a datos
│   ├── Modelos.kt           #   entidades: Paciente, Alerta, Equipo, Triage...
│   ├── Sesion.kt            #   enum Rol (5 roles) y SesionUsuario
│   ├── AlmacenSesion.kt     #   guarda la sesion en el almacenamiento privado de la app
│   ├── AuthApi.kt           #   contrato Retrofit + DTOs de autenticacion
│   ├── CensoApi.kt          #   albergues y pacientes (DTOs + contrato Retrofit)
│   ├── TriageApi.kt         #   evaluaciones de triage y confirmacion del medico
│   ├── RetrofitClient.kt    #   cliente HTTP (agrega Authorization: Bearer y detecta 401)
│   └── RepositorioSigep.kt  #   datos de la app
├── view/                    # interfaz (Jetpack Compose)
│   ├── Pantalla*.kt         #   pantallas
│   ├── Componentes.kt       #   componentes reutilizables
│   ├── FlujoRegistro.kt     #   formulario de registro de pacientes
│   └── theme/               #   colores, tipografia, tema
└── controller/              # logica que conecta vista y modelo
    ├── AuthController.kt    #   login y registro (llama a la API)
    ├── CensoController.kt   #   albergues y pacientes (sincroniza y registra)
    ├── TriageController.kt  #   evaluar, historial y confirmar el nivel (medico)
    ├── EscanerController.kt #   lee el texto de un documento con ML Kit (en el telefono)
    ├── SesionController.kt  #   quien esta conectado y con que rol (StateFlow)
    └── Navegacion.kt        #   pestanas (Pestana) y rutas (RutaCasos)
```

Reglas de dependencia: `model` no conoce a `view` ni a `controller`;
`view` usa `model` y `controller`; `controller` usa `model`.

Pendiente en ramas siguientes: mover la logica de estado que aun vive dentro
de algunas pantallas (casos, alertas, equipos) a controladores propios.

## Escáner de documentos en la app Android

- En el paso 1 del registro, **Escanear documento** abre la cámara (CameraX) con un marco de cédula; también se
  puede elegir una foto de la galería. El texto lo lee **ML Kit en el teléfono** (modelo incluido, funciona sin
  internet): la imagen no se guarda ni se envía a ningún servidor.
- `model/LectorDocumento.kt` (Kotlin puro, con pruebas) interpreta el texto y propone nombres, apellidos,
  número y tipo de documento (CC, TI, CE, PA) y grupo sanguíneo. Es solo una **propuesta**: los campos quedan
  editables, se avisa que hay que revisarlos y nada se registra hasta confirmar el resumen.
- El registro admite ahora el documento (opcional): `tipo_documento` y `numero_documento` viajan juntos a la API.
- Solo se pide el permiso de cámara al escanear; sin él (o sin cámara) se puede elegir una foto o escribir a mano.

## Triage en la app Android

- El nivel de triage (**Rojo, Amarillo, Verde, Negro**) ya no se elige a mano: lo **sugiere el servidor**
  al guardar una evaluación clínica (signos vitales, síntomas, estado) y lo **confirma un médico de triage**.
- Mientras no se confirma, la app muestra «Nivel sugerido» y «Pendiente de confirmación médica»; el detalle
  del paciente trae los motivos de la sugerencia, el puntaje, los datos que faltaron y el historial.
- La lista de Casos filtra por nivel, «Sin evaluar» y «Por confirmar» (estos últimos de más a menos grave).
- La condición clínica ya no se guarda en el dispositivo: vive en el servidor (`evaluaciones_triage`).
- Debajo de las reglas, el detalle muestra la **segunda opinión de la IA** (`view/SugerenciaIa.kt`): nivel, riesgo,
  confianza, probabilidad por nivel y los factores que más pesaron. Si la IA y las reglas no coinciden, la app lo
  avisa; si la IA no estuvo disponible, lo dice y el nivel sigue saliendo de las reglas. Solo el médico confirma.

## Sesión en la app Android

- Al iniciar sesión (o al registrarse, que inicia sesión automáticamente) el token y los datos del
  usuario se guardan en `AlmacenSesion`; al reabrir la app la sesión sigue abierta.
- `SesionController.sesion` es un `StateFlow<SesionUsuario?>`: si es `null` se muestra el login; si no,
  la app. Las pantallas leen el rol con `sesion.rol` (enum `Rol`).
- `RetrofitClient` agrega `Authorization: Bearer <token>` a toda petición. Si el servidor responde
  **401** a una petición con token (token vencido o cuenta desactivada), la sesión se cierra y se avisa.
- Al abrir la app se llama a `GET /api/auth/yo` para actualizar rol y nombre (el coordinador puede
  haberlos cambiado). Sin conexión se conserva la sesión guardada.

## Pestañas de la app según el rol

La barra inferior se arma con `Pestana.paraRol(rol)` (`controller/Navegacion.kt`). Cada rol ve como máximo 5 pestañas y la pantalla de inicio oculta los accesos a lo que su rol no ve. La seguridad real sigue estando en el backend (`permitirRoles`); ocultar una pestaña es solo comodidad.

| Rol | Pestañas |
|---|---|
| Brigadista de campo, Médico de triage | Inicio, Alertas, Casos |
| Administrador de albergue | Inicio, Alertas, Casos, Equipos, Reportes |
| Director de IPS | Inicio, Alertas, Equipos, Reportes |
| Coordinador municipal | Inicio, Alertas, Casos, Reportes, Usuarios |

La pestaña **Usuarios** (solo coordinador) lista cuentas con búsqueda y filtro por rol, y permite cambiar el rol o activar/desactivar una cuenta con `GET` y `PATCH /api/usuarios`.

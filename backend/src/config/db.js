require("dotenv").config();

const { Pool, types } = require("pg");
const { configuracionPool } = require("./dbConfig");

// BIGINT/BIGSERIAL (ids, COUNT) llegan como texto por defecto; los queremos como numero.
// Es seguro: los ids de este sistema nunca superan 2^53.
types.setTypeParser(types.builtins.INT8, (valor) => Number(valor));

const pool = new Pool(configuracionPool());

// Las bases en la nube cierran conexiones inactivas; sin este manejador el error tumbaria el proceso.
pool.on("error", (error) => {
  console.error("Conexion inactiva de PostgreSQL cerrada:", error.message);
});

module.exports = pool;

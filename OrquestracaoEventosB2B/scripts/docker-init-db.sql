-- Executado na primeira inicialização do volume PostgreSQL (docker-entrypoint-initdb.d)
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'eventos_b2b') THEN
    CREATE ROLE eventos_b2b WITH LOGIN PASSWORD 'eventos_b2b';
  END IF;
END
$$;

DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_database WHERE datname = 'eventos_b2b') THEN
    CREATE DATABASE eventos_b2b OWNER eventos_b2b;
  END IF;
END
$$;

GRANT ALL PRIVILEGES ON DATABASE eventos_b2b TO eventos_b2b;

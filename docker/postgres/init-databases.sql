-- Database-per-Service ilkesi: Her mikroservis kendi bağımsız veritabanını kullanır.
-- bookdb, PostgreSQL konteyneri tarafından POSTGRES_DB=bookdb ile otomatik oluşturulur.
CREATE DATABASE memberdb;
CREATE DATABASE borrowingdb;
CREATE DATABASE notificationdb;
CREATE DATABASE aidb;

\connect aidb
CREATE EXTENSION IF NOT EXISTS vector;

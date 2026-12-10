SELECT 'CREATE DATABASE "deploymentDb"'
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'deploymentDb')
\gexec

-- One logical database per microservice (database-per-service). Executed once, when the volume is created.
CREATE DATABASE authdb;
CREATE DATABASE userdb;
CREATE DATABASE orderdb;
CREATE DATABASE deliverydb;

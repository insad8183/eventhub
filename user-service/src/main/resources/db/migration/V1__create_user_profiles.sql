-- Profil applicatif d'un utilisateur.
-- Le COMPTE (mot de passe, rôles) vit dans Keycloak ; ici on ne garde que ce dont EventHub a besoin.
-- La clé primaire est le "sub" du JWT Keycloak : le même identifiant sera utilisé
-- par les autres services (booking-service stockera ce userId dans ses réservations).
CREATE TABLE user_profiles (
    id           UUID                     PRIMARY KEY,
    username     VARCHAR(100)             NOT NULL UNIQUE,
    email        VARCHAR(255),
    first_name   VARCHAR(100),
    last_name    VARCHAR(100),
    phone_number VARCHAR(30),
    city         VARCHAR(100),
    -- Verrou optimiste (@Version) : empêche deux mises à jour simultanées de s'écraser
    version      BIGINT                   NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL
);

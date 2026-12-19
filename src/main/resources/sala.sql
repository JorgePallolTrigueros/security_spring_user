-- Esquema para una base nueva de Sala 7. Las tablas existentes no se reemplazan.
CREATE TABLE `user` (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(50) NOT NULL,
    email VARCHAR(50) NOT NULL UNIQUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    rol VARCHAR(10) NOT NULL DEFAULT 'USER',
    status VARCHAR(50) NOT NULL DEFAULT 'ACTIVO',
    created TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    imagen VARCHAR(255),
    password VARCHAR(250) NOT NULL,
    CHECK (rol IN ('USER','ADMIN'))
);
CREATE TABLE address (
    user_id BIGINT PRIMARY KEY,
    content VARCHAR(250),
    FOREIGN KEY (user_id) REFERENCES `user`(id) ON DELETE CASCADE
);
CREATE TABLE movie (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    genre VARCHAR(60) NOT NULL,
    description VARCHAR(2000) NOT NULL,
    image VARCHAR(255) NOT NULL,
    anio INT NOT NULL,
    duracion INT NOT NULL,
    direccion VARCHAR(120) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE actor (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    nombre VARCHAR(120) NOT NULL,
    biography VARCHAR(2000),
    image VARCHAR(255)
);
CREATE TABLE movie_actor (
    id_movie BIGINT NOT NULL,
    id_actor BIGINT NOT NULL,
    actor_character VARCHAR(100),
    participation DATE,
    PRIMARY KEY (id_movie, id_actor),
    FOREIGN KEY (id_movie) REFERENCES movie(id) ON DELETE CASCADE,
    FOREIGN KEY (id_actor) REFERENCES actor(id)
);
CREATE TABLE movie_user (
    id_movie BIGINT NOT NULL,
    id_user BIGINT NOT NULL,
    valoration INT NOT NULL,
    critic VARCHAR(1000) NOT NULL,
    view_date TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id_movie, id_user),
    FOREIGN KEY (id_movie) REFERENCES movie(id) ON DELETE CASCADE,
    FOREIGN KEY (id_user) REFERENCES `user`(id) ON DELETE CASCADE,
    CHECK (valoration BETWEEN 1 AND 5)
);
CREATE TABLE gallery (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    id_movie BIGINT NOT NULL,
    url VARCHAR(255) NOT NULL,
    FOREIGN KEY (id_movie) REFERENCES movie(id) ON DELETE CASCADE
);
CREATE TABLE imagen (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    contenido MEDIUMBLOB NOT NULL,
    tipo VARCHAR(30) NOT NULL
);

package com.garza.tortilleriaerp.data

import java.security.MessageDigest

/*
 * Las contraseñas NUNCA se guardan tal cual: se guarda su huella
 * (hash SHA-256 con el usuario como sal). Al entrar se calcula la
 * huella de lo escrito y se compara.
 */
object Seguridad {

    fun huella(usuario: String, contrasena: String): String {
        val texto = usuario.trim().lowercase() + ":" + contrasena
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(texto.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun coincide(usuario: Usuario, contrasenaEscrita: String): Boolean =
        usuario.contrasenaHash == huella(usuario.usuario, contrasenaEscrita)
}

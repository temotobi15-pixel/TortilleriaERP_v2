package com.garza.tortilleriaerp.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/*
 * Las contraseñas NUNCA se guardan ni se sincronizan en texto
 * plano: solo viaja la huella (hash) con su sal.
 *
 * Formato actual (usuarios globales, 2026-12-21): PBKDF2 con
 * HMAC-SHA256, 120 000 iteraciones y sal aleatoria de 16 bytes
 * por contraseña. Se guarda en Usuario.contrasenaHash como
 * "pbkdf2$<iteraciones>$<sal base64>$<hash base64>", así la
 * sal viaja dentro del mismo campo y no hace falta columna
 * nueva. PBKDF2 es lento a propósito: si alguien obtiene la
 * tabla de la nube, probar contraseñas una por una le cuesta
 * muchísimo más que con un SHA-256 simple.
 *
 * Formato anterior: SHA-256 rápido con el usuario como sal
 * (64 caracteres hex). Sigue verificando para no dejar fuera
 * a nadie; al entrar bien, LoginScreen re-guarda la huella
 * en formato PBKDF2 (ver esLegado) y esa mejora sube sola.
 * Las contraseñas nuevas o cambiadas ya nacen en PBKDF2.
 */
object Seguridad {

    private const val ITERACIONES = 120_000
    private const val BYTES_SAL = 16
    private const val BITS_LLAVE = 256

    // Huella nueva para una contraseña recién escrita.
    fun nuevaHuella(contrasena: String): String {
        val sal = ByteArray(BYTES_SAL)
        SecureRandom().nextBytes(sal)
        val hash = derivar(contrasena, sal, ITERACIONES)
        return "pbkdf2\$$ITERACIONES\$" +
            Base64.encodeToString(sal, Base64.NO_WRAP) + "\$" +
            Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    // true si la huella guardada es del formato anterior
    // (SHA-256 rápido) y conviene migrarla al entrar.
    fun esLegado(contrasenaHash: String): Boolean =
        !contrasenaHash.startsWith("pbkdf2\$")

    fun coincide(usuario: Usuario, contrasenaEscrita: String): Boolean {
        val guardada = usuario.contrasenaHash
        if (esLegado(guardada)) {
            return MessageDigest.isEqual(
                guardada.toByteArray(Charsets.UTF_8),
                huellaLegado(usuario.usuario, contrasenaEscrita)
                    .toByteArray(Charsets.UTF_8)
            )
        }
        return try {
            val partes = guardada.split("\$")
            if (partes.size != 4) return false
            val iteraciones = partes[1].toInt()
            val sal = Base64.decode(partes[2], Base64.NO_WRAP)
            val esperado = Base64.decode(partes[3], Base64.NO_WRAP)
            val calculado = derivar(contrasenaEscrita, sal, iteraciones)
            MessageDigest.isEqual(esperado, calculado)
        } catch (e: Exception) {
            false
        }
    }

    private fun derivar(
        contrasena: String, sal: ByteArray, iteraciones: Int
    ): ByteArray {
        val spec = PBEKeySpec(
            contrasena.toCharArray(), sal, iteraciones, BITS_LLAVE
        )
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
    }

    // Formato anterior, solo para verificar huellas ya
    // guardadas antes de usuarios globales. No usar para
    // contraseñas nuevas.
    private fun huellaLegado(usuario: String, contrasena: String): String {
        val texto = usuario.trim().lowercase() + ":" + contrasena
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(texto.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

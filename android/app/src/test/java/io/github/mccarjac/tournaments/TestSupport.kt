package io.github.mccarjac.tournaments

import io.github.mccarjac.tournaments.auth.SecretBox

/** The real one needs the Android Keystore, which only exists on a device. */
object PlainSecretBox : SecretBox {
    override fun seal(plain: String) = "sealed:$plain"
    override fun open(sealed: String) = sealed.takeIf { it.startsWith("sealed:") }?.removePrefix("sealed:")
}

fun ocs(data: String, status: Int = 200) =
    """{"ocs":{"meta":{"status":"ok","statuscode":$status,"message":"OK"},"data":$data}}"""

fun fixture(name: String): String =
    checkNotNull(PlainSecretBox::class.java.getResource("/fixtures/$name.json")) { name }.readText()

package todov.model

/** Author of a commit. [email] is empty when the VCS gives none. */
data class Author(val name: String, val email: String = "") {
    /** `Ann <ann@x.org>`, or the name alone without an email. */
    val nameAndEmail: String get() = if (email.isEmpty()) name else "$name <$email>"

    /** Text in the first square brackets of the name: `Ann Lee [annie]` -> `annie`. The name without one. */
    val nickname: String get() = NICKNAME.find(name)?.groupValues?.get(1)?.trim()?.ifEmpty { null } ?: name

    companion object {
        private val NICKNAME = Regex("""\[([^\]]*)]""")
    }
}

/** How the Author column shows an [Author]. The workspace file stores the constant names, so keep them. */
enum class AuthorFormat(val displayName: String, val format: (Author) -> String) {
    NAME("Name", Author::name),

    /** The name, when the VCS gives no email. */
    EMAIL("Email", { it.email.ifEmpty { it.name } }),
    NAME_AND_EMAIL("Name and Email", Author::nameAndEmail),
    NICKNAME("Nickname", Author::nickname),
}

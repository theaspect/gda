package me.blzr.gda.structure

// Shared builders for tests that describe a build's bytecode by hand.

/** [from]'s method [fromMember] calls [to]'s [member]. */
internal fun call(from: String, to: String, member: String, fromMember: String = "run") =
    Reference(from, fromMember, to, member, ReferenceKind.CALL)

/** [from] extends or implements [to]. */
internal fun inherit(from: String, to: String) = Reference(from, "", to, "", ReferenceKind.INHERIT)

/** An interface shape for each of [names]. */
internal fun interfaces(vararg names: String) = names.associateWith { setOf("interface") }

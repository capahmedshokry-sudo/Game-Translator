package com.gametranslator.app

object Slang {
    private fun rule(p: String, to: String) =
        Regex("(?<![A-Za-z])(?:" + p + ")(?![A-Za-z])", RegexOption.IGNORE_CASE) to to

    private val rules = listOf(
        rule("""back ?door bonanza where that bitch is concerned""", "a great chance to sneak up on that woman"),
        rule("""no,? seriously""", "no, I am serious"),
        rule("""dude(,? dude)+""", "my friend"),
        rule("""dude|homie|homey|dawg|bro""", "my friend"),
        rule("""son of a bitch""", "scoundrel"),
        rule("""that bitch""", "that awful woman"),
        rule("""bitches""", "awful people"),
        rule("""bitch""", "awful person"),
        rule("""motherfuckers?|assholes?""", "scoundrel"),
        rule("""what the (fuck|hell)""", "what on earth"),
        rule("""fuck (you|off)""", "get lost"),
        rule("""fucking|goddamn""", ""),
        rule("""bullshit""", "nonsense"),
        rule("""shit""", "damn"),
        rule("""gonna""", "going to"),
        rule("""wanna""", "want to"),
        rule("""gotta""", "have to"),
        rule("""kinda""", "somewhat"),
        rule("""lemme""", "let me"),
        rule("""gimme""", "give me"),
        rule("""outta""", "out of"),
        rule("""ya|y'all""", "you"),
        rule("""'?cause|cuz""", "because"),
        rule("""ain't""", "is not"),
        rule("""cops""", "police"),
        rule("""chill( out)?""", "calm down"),
        rule("""freak(ing)? out""", "panic")
    )

    fun normalize(text: String): String {
        var s = text.replace('\u2019', '\'')
        for ((re, to) in rules) s = re.replace(s, to)
        return s.replace(Regex(" {2,}"), " ").trim()
    }
}

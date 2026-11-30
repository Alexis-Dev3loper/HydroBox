package com.hydrobox.app.ui.model

import com.hydrobox.app.api.DomainApiException

fun apiFeedback(code: String?): String = when {
    code == "api.invalid_response" -> "El servidor devolvió datos que la app no pudo interpretar."
    code == "http.401" || code?.startsWith("auth.") == true -> "Vuelve a iniciar sesión."
    code == "http.403" || code?.endsWith(".forbidden") == true -> "Tu cuenta no tiene permiso para esta acción."
    code == "http.404" -> "El registro ya no está disponible."
    code in setOf("http.409", "http.412") || code?.endsWith(".version_conflict") == true ->
        "El registro cambió. Actualiza la vista antes de volver a intentarlo."
    code == "http.422" || code?.endsWith(".validation_failed") == true -> "Revisa los datos ingresados."
    code?.startsWith("http.5") == true -> "El servidor no pudo completar la operación."
    else -> "Comprueba la conexión y vuelve a intentarlo."
}

fun apiFeedback(error: Throwable): String = apiFeedback((error as? DomainApiException)?.problem?.code)

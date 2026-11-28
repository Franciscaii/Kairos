package cl.seguimientoprecio;

import android.content.Context;
import android.content.SharedPreferences;

final class AppLanguage {
    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
    }

    static boolean english(Context context) {
        return preferences(context).getBoolean("english", false);
    }

    static String priceError(Context context, String message) {
        if (!english(context)) return message;
        if (message.startsWith("La tienda respondió con el código "))
            return message.replace("La tienda respondió con el código ", "The store returned status ");
        return switch (message) {
            case "Ya sigues este producto." -> "You are already tracking this product.";
            case "Usa el enlace HTTPS de la página del producto." -> "Use the HTTPS link to the product page.";
            case "La tienda tardó en responder. Intenta revisar de nuevo." -> "The store took too long to respond. Try again.";
            case "No se pudo conectar con la tienda. Revisa tu conexión e inténtalo de nuevo." ->
                "Could not reach the store. Check your connection and try again.";
            case "El enlace debe ser de una tienda pública." -> "Use a link to a public store.";
            case "La tienda devolvió un enlace incompleto." -> "The store returned an incomplete link.";
            case "La página tardó demasiado o es demasiado grande." -> "The page was too large or took too long to load.";
            case "La tienda devolvió demasiadas redirecciones." -> "The store redirected too many times.";
            case "La página tiene varios productos o precios. Abre la variante exacta." ->
                "This page has several products or prices. Open the exact variant.";
            case "La oferta de esta página no tiene un precio disponible para seguir." ->
                "This offer has no available price to track.";
            case "No encontré un precio público con moneda. Abre la ficha exacta del producto." ->
                "No public price and currency were found. Open the exact product page.";
            case "La tienda cambió la moneda del producto." -> "The store changed the product's currency.";
            case "La página cambió de producto o de variante." -> "The page changed to another product or variant.";
            default -> "Could not check the store. Try again.";
        };
    }
}

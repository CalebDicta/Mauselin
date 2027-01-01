import com.caleb.puentehid.HidIdentity;

public class HidIdentityTest {
    static int passed = 0, total = 0;
    static void check(String name, boolean cond) {
        total++;
        if (cond) passed++; else System.out.println("FALLO: " + name);
    }
    public static void main(String[] args) {
        check("nombre SDP Mauselin", "Mauselin".equals(HidIdentity.SDP_NAME));
        check("descripción receptor teclado y mouse",
            HidIdentity.SDP_DESCRIPTION.contains("Receptor")
            && HidIdentity.SDP_DESCRIPTION.contains("teclado")
            && HidIdentity.SDP_DESCRIPTION.contains("mouse"));
        check("subclase combo 0xC0", HidIdentity.SUBCLASS_COMBO == 0xC0);
        check("renombrar si se llama como el teléfono",
            HidIdentity.shouldRename("Galaxy S22"));
        check("no renombrar si ya es Mauselin",
            !HidIdentity.shouldRename("Mauselin"));
        check("guardar original actual",
            "Galaxy S22".equals(
                HidIdentity.originalToSave(null, "Galaxy S22")));
        check("original guardado manda tras muerte de la app",
            "Galaxy S22".equals(
                HidIdentity.originalToSave("Galaxy S22", "Mauselin")));
        check("no inventar original si ya era Mauselin",
            HidIdentity.originalToSave(null, "Mauselin") == null);
        check("restaurar al detener si sigue Mauselin",
            HidIdentity.shouldRestore("Galaxy S22", "Mauselin"));
        check("no pisar nombre cambiado por el usuario",
            !HidIdentity.shouldRestore("Galaxy S22", "Mi teléfono"));
        check("texto honesto menciona límite CoD",
            HidIdentity.whatTabletSees().contains("clase de dispositivo")
            && HidIdentity.whatTabletSees().contains("desemparejar"));
        check("scan discoverable 23", HidIdentity.isDiscoverable(23)
            && !HidIdentity.isDiscoverable(21) && !HidIdentity.isDiscoverable(0));
        check("adapterLine rojo si nombre telefono",
            HidIdentity.adapterLine("Galaxy S22", 23).contains("NO verá")
            || HidIdentity.adapterLine("Galaxy S22", 23).contains("verá «Galaxy"));
        check("adapterLine verde Mauselin visible",
            HidIdentity.adapterLine("Mauselin", 23).startsWith("🟢"));
        check("renameVerdict bloqueado guia manual",
            HidIdentity.renameVerdict(true, "Galaxy S22").contains("Alternativa manual"));
        check("renameVerdict verificado",
            HidIdentity.renameVerdict(true, "Mauselin").contains("verificado"));
        check("capture sin destino explica telefono",
            HidIdentity.captureLine(true, true, false).contains("seguir")
            && HidIdentity.captureLine(true, true, true).startsWith("🟢"));
        check("pairing steps desde cero",
            HidIdentity.pairingSteps().contains("desempareja")
            && HidIdentity.pairingSteps().contains("Hacerme visible"));
        System.out.println("HidIdentity: " + passed + "/" + total);
        if (passed != total) System.exit(1);
    }
}

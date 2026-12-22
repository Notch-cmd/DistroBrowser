package com.ejemplo.minavegador;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String INICIO = "resource://android/assets/inicio.html";
    private static final String AMO = "https://addons.mozilla.org/firefox/downloads/latest/";
    private static GeckoRuntime runtime;

    private static class Pestana {
        GeckoSession sesion;
        String url = INICIO;
        String titulo = "Inicio";
        boolean atras;
    }

    private final List<Pestana> pestanas = new ArrayList<>();
    private Pestana actual;
    private GeckoView vista;
    private EditText barra;
    private ProgressBar progreso;
    private Button contador;
    private LinearLayout herramientas;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        if (runtime == null) runtime = GeckoRuntime.create(getApplicationContext());
        armarPantalla();
        prepararExtensiones();
        Uri enlace = getIntent().getData();
        nuevaPestana(enlace == null ? INICIO : enlace.toString());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getData() != null) nuevaPestana(i.getData().toString());
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private Button boton(String texto, View.OnClickListener accion) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(texto);
        b.setTextColor(Color.WHITE);
        b.setTextSize(18);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setOnClickListener(accion);
        return b;
    }

    private void armarPantalla() {
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(Color.rgb(32, 33, 36));
        raiz.setFitsSystemWindows(true);

        barra = new EditText(this);
        barra.setSingleLine(true);
        barra.setHint("Buscar o escribir direccion");
        barra.setTextColor(Color.WHITE);
        barra.setHintTextColor(Color.GRAY);
        barra.setSelectAllOnFocus(true);
        barra.setImeOptions(EditorInfo.IME_ACTION_GO);
        barra.setOnEditorActionListener((v, id, evento) -> {
            if (evento != null && evento.getAction() != KeyEvent.ACTION_DOWN) return true;
            ir(barra.getText().toString().trim());
            return true;
        });
        raiz.addView(barra, new LinearLayout.LayoutParams(-1, -2));

        progreso = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        raiz.addView(progreso, new LinearLayout.LayoutParams(-1, dp(3)));

        vista = new GeckoView(this);
        raiz.addView(vista, new LinearLayout.LayoutParams(-1, 0, 1));

        herramientas = new LinearLayout(this);
        herramientas.setGravity(Gravity.CENTER);
        contador = boton("1", v -> verPestanas());
        Button[] botones = {
            boton("\u2190", v -> actual.sesion.goBack()),
            boton("\u2192", v -> actual.sesion.goForward()),
            boton("\u2302", v -> actual.sesion.loadUri(INICIO)),
            boton("\u21bb", v -> actual.sesion.reload()),
            contador,
            boton("\ud83e\udde9", v -> menuExtensiones())
        };
        for (Button b : botones) herramientas.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        raiz.addView(herramientas);
        setContentView(raiz);
    }

    private void ir(String texto) {
        if (texto.isEmpty()) return;
        String url;
        if (texto.contains("://")) url = texto;
        else if (texto.contains(".") && !texto.contains(" ")) url = "https://" + texto;
        else url = "https://www.bing.com/search?q=" + Uri.encode(texto);
        actual.sesion.loadUri(url);
        barra.clearFocus();
        getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(barra.getWindowToken(), 0);
        vista.requestFocus();
    }

    private Pestana crearPestana() {
        Pestana p = new Pestana();
        p.sesion = new GeckoSession();
        p.sesion.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession s, String url,
                    List<ContentPermission> permisos, Boolean gesto) {
                p.url = url == null ? INICIO : url;
                if (p == actual) pintarBarra();
            }
            @Override
            public void onCanGoBack(GeckoSession s, boolean puede) {
                p.atras = puede;
            }
            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                Pestana nueva = crearPestana();   // GeckoView abre la sesion
                pestanas.add(nueva);
                vista.post(() -> mostrar(nueva));
                return GeckoResult.fromValue(nueva.sesion);
            }
        });
        p.sesion.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onProgressChange(GeckoSession s, int avance) {
                if (p != actual) return;
                progreso.setProgress(avance);
                progreso.setVisibility(avance < 100 ? View.VISIBLE : View.INVISIBLE);
            }
        });
        p.sesion.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String titulo) {
                if (titulo != null) p.titulo = titulo;
            }
            @Override
            public void onFullScreen(GeckoSession s, boolean completa) {
                int ver = completa ? View.GONE : View.VISIBLE;
                barra.setVisibility(ver);
                herramientas.setVisibility(ver);
            }
            @Override
            public void onCloseRequest(GeckoSession s) {
                cerrar(p);
            }
        });
        return p;
    }

    private void nuevaPestana(String url) {
        Pestana p = crearPestana();
        p.sesion.open(runtime);
        pestanas.add(p);
        mostrar(p);
        p.sesion.loadUri(url);
    }

    private void mostrar(Pestana p) {
        if (actual != null) {
            actual.sesion.setActive(false);
            vista.releaseSession();
        }
        actual = p;
        vista.setSession(p.sesion);
        p.sesion.setActive(true);
        progreso.setVisibility(View.INVISIBLE);
        pintarBarra();
    }

    private void pintarBarra() {
        barra.setText(actual.url.equals(INICIO) ? "" : actual.url);
        contador.setText("[" + pestanas.size() + "]");
    }

    private void cerrar(Pestana p) {
        int i = pestanas.indexOf(p);
        if (i < 0) return;
        pestanas.remove(i);
        if (p == actual) {
            vista.releaseSession();
            actual = null;
        }
        p.sesion.close();
        if (pestanas.isEmpty()) nuevaPestana(INICIO);
        else if (actual == null) mostrar(pestanas.get(Math.max(0, i - 1)));
        else pintarBarra();
    }

    private void verPestanas() {
        String[] nombres = new String[pestanas.size()];
        for (int i = 0; i < nombres.length; i++) nombres[i] = pestanas.get(i).titulo;
        new AlertDialog.Builder(this)
                .setTitle("Pestanas")
                .setItems(nombres, (d, i) -> mostrar(pestanas.get(i)))
                .setPositiveButton("Nueva", (d, w) -> nuevaPestana(INICIO))
                .setNegativeButton("Cerrar actual", (d, w) -> cerrar(actual))
                .show();
    }

    // ---------- Extensiones de Firefox ----------

    private WebExtensionController extensiones() {
        return runtime.getWebExtensionController();
    }

    private void prepararExtensiones() {
        extensiones().setPromptDelegate(new WebExtensionController.PromptDelegate() {
            @Override
            public GeckoResult<WebExtension.PermissionPromptResponse> onInstallPromptRequest(
                    WebExtension ext, String[] permisos, String[] origenes, String[] datos) {
                GeckoResult<WebExtension.PermissionPromptResponse> respuesta = new GeckoResult<>();
                String detalle = "Permisos: " + String.join(", ", permisos)
                        + "\n\nSitios: " + String.join(", ", origenes);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Instalar " + ext.metaData.name)
                        .setMessage(detalle)
                        .setCancelable(false)
                        .setPositiveButton("Instalar", (d, w) -> respuesta.complete(
                                new WebExtension.PermissionPromptResponse(true, false, false)))
                        .setNegativeButton("Cancelar", (d, w) -> respuesta.complete(
                                new WebExtension.PermissionPromptResponse(false, false, false)))
                        .show();
                return respuesta;
            }
        });
    }

    private void menuExtensiones() {
        String[] opciones = {"Instalar uBlock Origin (anuncios)", "Instalar Dark Reader (modo oscuro)",
                "Instalar otra por enlace .xpi", "Quitar extensiones"};
        new AlertDialog.Builder(this).setTitle("Extensiones").setItems(opciones, (d, i) -> {
            if (i == 0) instalar(AMO + "ublock-origin/latest.xpi");
            else if (i == 1) instalar(AMO + "darkreader/latest.xpi");
            else if (i == 2) pedirEnlace();
            else quitar();
        }).show();
    }

    private void pedirEnlace() {
        EditText campo = new EditText(this);
        campo.setHint("https://addons.mozilla.org/...xpi");
        new AlertDialog.Builder(this).setTitle("Enlace del .xpi").setView(campo)
                .setPositiveButton("Instalar", (d, w) -> instalar(campo.getText().toString().trim()))
                .show();
    }

    private void aviso(String texto) {
        Toast.makeText(this, texto, Toast.LENGTH_LONG).show();
    }

    private void instalar(String url) {
        aviso("Descargando extension...");
        extensiones().install(url, WebExtensionController.INSTALLATION_METHOD_MANAGER).accept(
                ext -> aviso("Extension instalada. Recarga la pagina."),
                error -> aviso("No se instalo: " + error));
    }

    private void quitar() {
        extensiones().list().accept(lista -> {
            if (lista == null || lista.isEmpty()) {
                aviso("No hay extensiones instaladas");
                return;
            }
            String[] nombres = new String[lista.size()];
            for (int i = 0; i < nombres.length; i++) nombres[i] = lista.get(i).metaData.name;
            new AlertDialog.Builder(this).setTitle("Toca para quitar")
                    .setItems(nombres, (d, i) -> extensiones().uninstall(lista.get(i))).show();
        });
    }

    @Override
    public void onBackPressed() {
        if (actual.atras) actual.sesion.goBack();
        else if (pestanas.size() > 1) cerrar(actual);
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        vista.releaseSession();
        for (Pestana p : pestanas) p.sesion.close();
        super.onDestroy();
    }
}

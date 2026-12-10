package dev.tabs9fe.highendunlocker;

import android.content.Context;
import android.graphics.Point;
import android.os.Build;
import android.util.Log;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Faz o One UI Home receber "HighEnd" ao ler UMA Floating Feature.
 * Tudo acontece em memoria, somente dentro do processo do Launcher.
 */
public final class HighEndHook implements IXposedHookLoadPackage {

    private static final String TAG = "TabS9FE-HighEnd";

    private static final String TARGET_PACKAGE = "com.sec.android.app.launcher";
    private static final String FEATURE_CLASS = "com.samsung.android.feature.SemFloatingFeature";
    private static final String TARGET_KEY = "SEC_FLOATING_FEATURE_LAUNCHER_CONFIG_ANIMATION_TYPE";
    private static final String TARGET_VALUE = "HighEnd";

    /** Limite de leituras registradas por processo, para nao inundar o log. */
    private static final int MAX_LOGGED_CALLS = 5;
    private static final int MAX_STACK_FRAMES = 14;

    private final AtomicBoolean installed = new AtomicBoolean();
    private final AtomicInteger launcherCalls = new AtomicInteger();
    private final AtomicInteger marginCalls = new AtomicInteger();
    /** Separa a chamada feita pelo proprio modulo das chamadas reais do Launcher. */
    private final ThreadLocal<Boolean> inSelfTest = new ThreadLocal<>();

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (!TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }
        if (!installed.compareAndSet(false, true)) {
            return;
        }
        try {
            install(lpparam);
        } catch (Throwable t) {
            // Nunca deixar uma falha do modulo derrubar o Launcher.
            error("FALHA ao instalar o modulo", t);
        }
    }

    private void install(XC_LoadPackage.LoadPackageParam lpparam) {
        info("Modulo " + BuildConfig.VERSION_NAME + " carregado em " + lpparam.processName
                + " (Android API " + Build.VERSION.SDK_INT
                + ", API Xposed " + XposedBridge.getXposedVersion() + ")");

        Class<?> featureClass = findFeatureClass(lpparam.classLoader);
        info("Classe encontrada: " + featureClass.getName()
                + " | classloader=" + featureClass.getClassLoader());

        int hooks = 0;
        // Caminho principal.
        if (hookGetString(featureClass, "getString(String)", String.class)) {
            hooks++;
        }
        // Sobrecarga com valor padrao: cobre o caso de o Launcher usar esta variante.
        // Filtra a mesma chave; se o metodo nao existir, e ignorada.
        if (hookGetString(featureClass, "getString(String,String)", String.class, String.class)) {
            hooks++;
        }

        if (hooks == 0) {
            warn("FALHA: nenhum hook instalado");
            return;
        }
        // Diagnostico independente: registra as margens calculadas pelo One UI Home.
        installWorkspaceMarginDiagnostic(lpparam.classLoader);
        selfTest(featureClass);
    }


    /**
     * Apenas observa o resultado de HomeMarginCalculator. Nao altera Point,
     * argumentos, preferencias ou configuracoes do Launcher.
     */
    private void installWorkspaceMarginDiagnostic(ClassLoader classLoader) {
        final String className = "com.honeyspace.ui.common.workspace.HomeMarginCalculator";
        try {
            XposedHelpers.findAndHookMethod(
                    className,
                    classLoader,
                    "getWorkspaceMargin",
                    Context.class,
                    boolean.class,
                    boolean.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            try {
                                if (param.hasThrowable()) {
                                    warn("MARGIN DIAG: getWorkspaceMargin lancou excecao: "
                                            + param.getThrowable());
                                    return;
                                }

                                int call = marginCalls.incrementAndGet();
                                if (call > 12) {
                                    return;
                                }

                                Object result = param.getResult();
                                if (result instanceof Point) {
                                    Point point = (Point) result;
                                    info("MARGIN DIAG (" + call + "): "
                                            + "isPreview=" + param.args[1]
                                            + ", useHideHotseat=" + param.args[2]
                                            + ", resultado=Point(x=" + point.x
                                            + ", y=" + point.y + ")");
                                } else {
                                    info("MARGIN DIAG (" + call + "): "
                                            + "isPreview=" + param.args[1]
                                            + ", useHideHotseat=" + param.args[2]
                                            + ", resultado=" + result
                                            + " (tipo=" + (result == null ? "null"
                                            : result.getClass().getName()) + ")");
                                }
                            } catch (Throwable t) {
                                error("Erro no diagnostico de margens", t);
                            }
                        }
                    }
            );
            info("HOOK INSTALADO: HomeMarginCalculator.getWorkspaceMargin(Context, boolean, boolean) [somente leitura]");
        } catch (Throwable t) {
            error("NAO FOI POSSIVEL instalar diagnostico em "
                    + className + ".getWorkspaceMargin", t);
        }
    }

    /**
     * A classe pertence ao framework. O classloader do app delega ao pai (boot),
     * e o BootClassLoader direto fica como segunda tentativa.
     */
    private Class<?> findFeatureClass(ClassLoader appClassLoader) {
        try {
            return XposedHelpers.findClass(FEATURE_CLASS, appClassLoader);
        } catch (Throwable t) {
            warn("Classe nao achada pelo classloader do app; tentando BootClassLoader (" + t + ")");
            return XposedHelpers.findClass(FEATURE_CLASS, null);
        }
    }

    private boolean hookGetString(Class<?> featureClass, String signature, Class<?>... parameterTypes) {
        Object[] typesAndCallback = new Object[parameterTypes.length + 1];
        System.arraycopy(parameterTypes, 0, typesAndCallback, 0, parameterTypes.length);
        typesAndCallback[parameterTypes.length] = newHook(signature);
        try {
            XposedHelpers.findAndHookMethod(featureClass, "getString", typesAndCallback);
            info("HOOK INSTALADO: " + signature);
            return true;
        } catch (NoSuchMethodError e) {
            warn("Metodo ausente neste framework: " + signature);
            return false;
        } catch (Throwable t) {
            error("FALHA ao instalar hook em " + signature, t);
            return false;
        }
    }

    private XC_MethodHook newHook(final String signature) {
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    // Qualquer outra chave segue intacta.
                    if (!TARGET_KEY.equals(param.args[0])) {
                        return;
                    }
                    // Se o metodo original lancou excecao, preservar o comportamento dele.
                    if (param.hasThrowable()) {
                        warn(signature + " lancou excecao no original; nada foi alterado: "
                                + param.getThrowable());
                        return;
                    }
                    Object original = param.getResult();
                    param.setResult(TARGET_VALUE);
                    report(signature, original);
                } catch (Throwable t) {
                    error("Erro dentro do hook " + signature, t);
                }
            }
        };
    }

    private void report(String signature, Object original) {
        String change = signature + ": original=" + original + " -> devolvido=" + TARGET_VALUE;
        if (Boolean.TRUE.equals(inSelfTest.get())) {
            info("AUTOTESTE " + change);
            return;
        }
        int call = launcherCalls.incrementAndGet();
        if (call > MAX_LOGGED_CALLS) {
            return;
        }
        info("LAUNCHER LEU a chave (" + call + ") " + change);
        if (call == 1) {
            info("Chamado por: " + describeCaller());
        }
    }

    /**
     * Le a chave uma vez para provar que o hook intercepta neste processo.
     * Isso NAO prova que o Launcher le a chave: para isso vale a linha "LAUNCHER LEU".
     */
    private void selfTest(Class<?> featureClass) {
        inSelfTest.set(Boolean.TRUE);
        try {
            Object feature = XposedHelpers.callStaticMethod(featureClass, "getInstance");
            Object value = XposedHelpers.callMethod(feature, "getString", TARGET_KEY);
            if (TARGET_VALUE.equals(value)) {
                info("AUTOTESTE OK: a leitura retornou " + value);
            } else {
                warn("AUTOTESTE FALHOU: a leitura retornou " + value);
            }
        } catch (Throwable t) {
            error("AUTOTESTE nao pode ser executado (hooks continuam instalados)", t);
        } finally {
            inSelfTest.remove();
        }
    }

    private static String describeCaller() {
        StringBuilder out = new StringBuilder();
        int frames = 0;
        for (StackTraceElement frame : new Throwable().getStackTrace()) {
            if (frame.getClassName().startsWith("dev.tabs9fe.")) {
                continue;
            }
            if (frames > 0) {
                out.append(" <- ");
            }
            out.append(frame.getClassName()).append('.').append(frame.getMethodName());
            if (++frames == MAX_STACK_FRAMES) {
                break;
            }
        }
        return out.toString();
    }

    private static void info(String message) {
        Log.i(TAG, message);
        XposedBridge.log(TAG + ": " + message);
    }

    private static void warn(String message) {
        Log.w(TAG, message);
        XposedBridge.log(TAG + ": " + message);
    }

    private static void error(String message, Throwable t) {
        Log.e(TAG, message, t);
        XposedBridge.log(TAG + ": " + message);
        XposedBridge.log(t);
    }
}

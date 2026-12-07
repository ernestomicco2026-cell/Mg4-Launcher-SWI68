package com.mg4.launcher.svc;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

/**
 * La leva delle frecce letta direttamente dalla macchina: {@code CarLampManager}, proprietà
 * {@code 0x21409326}. È un evento, non un polling; in {@link com.mg4.launcher.ui.IndicatorCam}
 * resta solo un controllo lento della proprietà di sistema come riserva.
 */
public final class LampEvents {

    private static final int TURN_PROP_ID = 0x21409326;
    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Listener {
        void onLamp(int value);
    }

    private static Listener listener;
    private static Context app;
    private static Object car, lamp, callback;
    private static Class<?> callbackClass;
    private static boolean started, active;

    private LampEvents() {
    }

    public static void start(Context context, Listener value) {
        synchronized (LOCK) {
            listener = value;
            app = context.getApplicationContext();
            if (started) return;
            started = true;
        }
        Thread thread = new Thread(LampEvents::connect, "lamp-events");
        thread.setDaemon(true);
        thread.start();
    }

    public static void stop() {
        Object oldCar, oldLamp, oldCallback;
        Class<?> oldClass;
        synchronized (LOCK) {
            listener = null;
            if (!started) return;
            started = false;
            active = false;
            oldCar = car;
            oldLamp = lamp;
            oldCallback = callback;
            oldClass = callbackClass;
            car = null;
            lamp = null;
            callback = null;
            callbackClass = null;
        }
        if (oldLamp != null && oldCallback != null && oldClass != null) {
            try {
                oldLamp.getClass().getMethod("unregisterCallback", oldClass).invoke(oldLamp, oldCallback);
            } catch (Throwable ignored) {
            }
        }
        if (oldCar != null) {
            try {
                oldCar.getClass().getMethod("disconnect").invoke(oldCar);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean active() {
        synchronized (LOCK) {
            return active;
        }
    }

    private static void connect() {
        Context ctx;
        synchronized (LOCK) {
            if (!started) return;
            ctx = app;
        }
        try {
            Class<?> carClass = Class.forName("android.car.Car");
            ServiceConnection connection = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder binder) {
                    register();
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    synchronized (LOCK) {
                        active = false;
                    }
                    Diag.put("indicatore.eventi", "CarService scollegato · fallback polling");
                }
            };
            Object instance = carClass.getMethod("createCar", Context.class, ServiceConnection.class)
                    .invoke(null, ctx, connection);
            if (instance == null) throw new IllegalStateException("createCar null");
            synchronized (LOCK) {
                if (!started) {
                    try {
                        carClass.getMethod("disconnect").invoke(instance);
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                car = instance;
            }
            carClass.getMethod("connect").invoke(instance);
        } catch (Throwable t) {
            Diag.put("indicatore.eventi", "non disponibile · " + cause(t) + " · fallback polling");
        }
    }

    private static void register() {
        Object instance;
        synchronized (LOCK) {
            if (!started || active) return;
            instance = car;
        }
        if (instance == null) return;
        try {
            Object manager = instance.getClass().getMethod("getCarManager", String.class)
                    .invoke(instance, "lamp");
            Class<?> iface = Class.forName("android.car.hardware.CarLampManager$CarLampEventCallback");
            InvocationHandler handler = (proxy, method, args) -> {
                if (method == null) return null;
                if (method.getDeclaringClass() == Object.class) {
                    if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                    if ("equals".equals(method.getName())) return args != null && args.length > 0 && proxy == args[0];
                    return "CarLampEventCallback";
                }
                if ("onChangeEvent".equals(method.getName()) && args != null && args.length > 0 && args[0] != null) {
                    Object value = args[0];
                    int propertyId = (Integer) value.getClass().getMethod("getPropertyId").invoke(value);
                    if (propertyId == TURN_PROP_ID) {
                        Object raw = value.getClass().getMethod("getValue").invoke(value);
                        if (raw instanceof Integer) deliver((Integer) raw);
                    }
                }
                return null;
            };
            Object proxy = Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, handler);
            manager.getClass().getMethod("registerCallback", iface).invoke(manager, proxy);
            boolean keep;
            synchronized (LOCK) {
                keep = started;
                if (keep) {
                    lamp = manager;
                    callback = proxy;
                    callbackClass = iface;
                    active = true;
                }
            }
            if (!keep) {
                try {
                    manager.getClass().getMethod("unregisterCallback", iface).invoke(manager, proxy);
                } catch (Throwable ignored) {
                }
                return;
            }
            Diag.put("indicatore.eventi", "registrato · CarLampManager 0x21409326");
        } catch (Throwable t) {
            Diag.put("indicatore.eventi", "non disponibile · " + cause(t) + " · fallback polling");
        }
    }

    private static void deliver(int value) {
        Listener current;
        synchronized (LOCK) {
            current = listener;
        }
        if (current == null) return;
        MAIN.post(() -> {
            Listener still;
            synchronized (LOCK) {
                still = listener;
            }
            if (still != null) still.onLamp(value);
        });
    }

    private static String cause(Throwable t) {
        Throwable c = t;
        while (c instanceof java.lang.reflect.InvocationTargetException && c.getCause() != null) c = c.getCause();
        String m = c.getMessage();
        return c.getClass().getSimpleName() + (m == null || m.isEmpty() ? "" : " (" + (m.length() > 80 ? m.substring(0, 80) : m) + ")");
    }
}

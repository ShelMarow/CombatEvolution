package net.shelmarow.combat_evolution.client.camera;

public enum CameraEase {
    LINEAR, SMOOTH, EASE_IN, EASE_OUT, EASE_IN_OUT, SINE_IN_OUT, CUBIC_IN, CUBIC_OUT,
    CUBIC_IN_OUT, QUINT_IN_OUT, EXPO_IN_OUT, HOLD;

    public double apply(double t) {
        t = Math.max(0, Math.min(1, t));
        return switch (this) {
            case LINEAR -> t;
            case SMOOTH -> t * t * (3 - 2 * t);
            case EASE_IN -> t * t;
            case EASE_OUT -> 1 - (1 - t) * (1 - t);
            case EASE_IN_OUT -> t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
            case SINE_IN_OUT -> (1 - Math.cos(Math.PI * t)) / 2;
            case CUBIC_IN -> t * t * t;
            case CUBIC_OUT -> 1 - Math.pow(1 - t, 3);
            case CUBIC_IN_OUT -> t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
            case QUINT_IN_OUT -> t < 0.5 ? 16 * Math.pow(t, 5) : 1 - Math.pow(-2 * t + 2, 5) / 2;
            case EXPO_IN_OUT -> t == 0 || t == 1 ? t : t < 0.5 ? Math.pow(2, 20 * t - 10) / 2 : (2 - Math.pow(2, -20 * t + 10)) / 2;
            case HOLD -> t < 1 ? 0 : 1;
        };
    }
}

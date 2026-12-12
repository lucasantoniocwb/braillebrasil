/*
 * BrailleBrasil - teclado braille para Android
 * Copyright (C) 2026 Lucas Antonio Ferreira de Oliveira
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package br.braillebrasil.teclado;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

import android.content.Context;
import android.content.SharedPreferences;

/** O pouco que o teclado guarda: eco, calibração e apps com entrega um a um. */
final class Preferencias {
    static final int ECO_NADA = 0;
    static final int ECO_CARACTERES = 1;
    static final int ECO_PALAVRAS = 2;
    static final int ECO_AMBOS = 3;

    private static final String ARQUIVO = "braillebrasil";
    private static final String ECO = "eco";
    private static final String UM_A_UM = "apps_um_a_um";
    private static final String CALIBRACAO = "calibracao";
    private static final String INVERTIDO = "invertido";

    private final SharedPreferences sp;

    private static final String REGISTRO = "registro";

    // Guardadas na área do aparelho disponível antes do primeiro desbloqueio,
    // para o teclado funcionar também na tela de bloqueio depois de ligar.
    Preferencias(Context context) {
        sp = context.getApplicationContext().createDeviceProtectedStorageContext()
                .getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE);
    }

    /** Traz as preferências da versão anterior, guardadas na área comum. */
    static void migrar(Context context) {
        Context dp = context.getApplicationContext().createDeviceProtectedStorageContext();
        try {
            dp.moveSharedPreferencesFrom(context.getApplicationContext(), ARQUIVO);
        } catch (RuntimeException e) {
            // Nada a migrar.
        }
    }

    boolean registro() {
        return sp.getBoolean(REGISTRO, false);
    }

    void registro(boolean ligado) {
        sp.edit().putBoolean(REGISTRO, ligado).apply();
    }

    int eco() {
        return sp.getInt(ECO, ECO_CARACTERES);
    }

    int proximoEco() {
        int e = (eco() + 1) % 4;
        sp.edit().putInt(ECO, e).apply();
        return e;
    }

    boolean umAUm(String app) {
        return app != null && sp.getStringSet(UM_A_UM, new HashSet<String>()).contains(app);
    }

    /** Alterna o modo do app; devolve true se ficou um a um. */
    boolean alternarUmAUm(String app) {
        Set<String> s = new HashSet<String>(sp.getStringSet(UM_A_UM, new HashSet<String>()));
        boolean agora;
        if (s.contains(app)) {
            s.remove(app);
            agora = false;
        } else {
            s.add(app);
            agora = true;
        }
        sp.edit().putStringSet(UM_A_UM, s).apply();
        return agora;
    }

    Set<String> appsUmAUm() {
        return new TreeSet<String>(sp.getStringSet(UM_A_UM, new HashSet<String>()));
    }

    void voltarAoPadrao(String app) {
        Set<String> s = new HashSet<String>(sp.getStringSet(UM_A_UM, new HashSet<String>()));
        s.remove(app);
        sp.edit().putStringSet(UM_A_UM, s).apply();
    }

    boolean invertido() {
        return sp.getBoolean(INVERTIDO, false);
    }

    // ------------------------------------------------------------------
    //              suspensão do leitor de tela e motor de voz

    static final int SUSPENDER_NUNCA = 0;
    static final int SUSPENDER_UM_A_UM = 1;
    static final int SUSPENDER_SEMPRE = 2;

    private static final String SUSPENDER = "suspender_leitor";
    private static final String SUSPENSOS = "leitores_suspensos";
    private static final String SUSPENSOS_EM = "leitores_suspensos_em";
    private static final String MOTOR = "motor_de_voz";

    /** Quando suspender o leitor de tela enquanto o teclado está aberto. */
    int suspender() {
        return sp.getInt(SUSPENDER, SUSPENDER_NUNCA);
    }

    void suspender(int quando) {
        sp.edit().putInt(SUSPENDER, quando).apply();
    }

    /**
     * Os leitores de tela que o teclado pediu para desligar e ainda não
     * confirmou religados. Vazio quando o teclado não suspendeu nada.
     */
    Set<String> suspensos() {
        return new HashSet<String>(sp.getStringSet(SUSPENSOS, new HashSet<String>()));
    }

    long suspensosEm() {
        return sp.getLong(SUSPENSOS_EM, 0);
    }

    /** Grava já no disco: se o processo morrer, o leitor ainda é religado. */
    void marcarSuspensos(Set<String> ids) {
        sp.edit().putStringSet(SUSPENSOS, new HashSet<String>(ids))
                .putLong(SUSPENSOS_EM, System.currentTimeMillis()).commit();
    }

    void limparSuspensos() {
        sp.edit().remove(SUSPENSOS).remove(SUSPENSOS_EM).commit();
    }

    /** O pacote do motor de voz do teclado, ou "" para o padrão do sistema. */
    String motor() {
        return sp.getString(MOTOR, "");
    }

    void motor(String pacote) {
        sp.edit().putString(MOTOR, pacote == null ? "" : pacote).apply();
    }

    /** Guarda os seis pontos como frações da largura e da altura. */
    void salvarCalibracao(Disposicao d, int largura, int altura, boolean invertido) {
        StringBuilder sb = new StringBuilder();
        for (Disposicao.Toque t : d.teclas()) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append((float) t.x / largura).append(',').append((float) t.y / altura);
        }
        sp.edit().putString(CALIBRACAO, sb.toString()).putBoolean(INVERTIDO, invertido).apply();
    }

    /** A disposição calibrada, ou null. */
    Disposicao disposicao(Context context, int largura, int altura) {
        String s = sp.getString(CALIBRACAO, null);
        if (s == null) {
            return null;
        }
        try {
            String[] pontos = s.split(";");
            if (pontos.length != Disposicao.PONTOS) {
                return null;
            }
            Disposicao.Toque[] t = new Disposicao.Toque[Disposicao.PONTOS];
            for (int i = 0; i < pontos.length; i++) {
                String[] xy = pontos[i].split(",");
                t[i] = new Disposicao.Toque(-1, Math.round(Float.parseFloat(xy[0]) * largura),
                        Math.round(Float.parseFloat(xy[1]) * altura));
            }
            return Disposicao.dosDedos(context, t);
        } catch (RuntimeException e) {
            return null;
        }
    }
}

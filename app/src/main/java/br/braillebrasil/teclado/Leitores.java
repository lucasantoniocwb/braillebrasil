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
import java.util.List;
import java.util.Set;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;

/** Os leitores de tela ligados no aparelho. */
final class Leitores {
    private Leitores() {
    }

    // Pacotes de leitores de tela conhecidos (TalkBack do Google e da
    // Samsung, Jieshuo), para o caso de algum não se declarar com fala.
    private static final String[] CONHECIDOS = { "com.google.android.marvin.talkback",
            "com.samsung.android.accessibility.talkback", "com.android.talkback",
            "com.nirenr." };

    /**
     * Os ids dos leitores de tela ligados agora, fora o próprio BrailleBrasil:
     * serviços de acessibilidade com fala ou de um leitor conhecido. Consultar
     * a lista bloqueia um pouco; não chamar a cada toque.
     */
    static Set<String> ligados(Context context, AccessibilityManager am) {
        Set<String> saida = new HashSet<String>();
        if (am == null || !am.isEnabled()) {
            return saida;
        }
        List<AccessibilityServiceInfo> l = am.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        if (l == null) {
            return saida;
        }
        String meu = context.getPackageName() + "/";
        for (AccessibilityServiceInfo i : l) {
            String id = i.getId();
            if (id == null || id.startsWith(meu)) {
                continue;
            }
            boolean leitor = (i.feedbackType & AccessibilityServiceInfo.FEEDBACK_SPOKEN) != 0;
            for (String p : CONHECIDOS) {
                leitor |= id.startsWith(p);
            }
            if (leitor) {
                saida.add(id);
            }
        }
        return saida;
    }

    /**
     * Algum destes serviços está ligado nas configurações? A configuração muda
     * no instante em que o atalho é usado, antes de o serviço terminar de
     * iniciar ou de parar; por isso o atalho nunca é tocado duas vezes por
     * engano enquanto o leitor ainda está subindo.
     */
    static boolean ligadosNasConfiguracoes(Context context, Set<String> ids) {
        String s = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s == null || s.isEmpty()) {
            return false;
        }
        Set<ComponentName> procurados = new HashSet<ComponentName>();
        for (String id : ids) {
            ComponentName c = ComponentName.unflattenFromString(id);
            if (c != null) {
                procurados.add(c);
            }
        }
        for (String parte : s.split(":")) {
            ComponentName c = ComponentName.unflattenFromString(parte);
            if (c != null && procurados.contains(c)) {
                return true;
            }
        }
        return false;
    }
}

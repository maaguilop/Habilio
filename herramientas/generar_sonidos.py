"""
Genera los sonidos de retroalimentación de Habilio (app/src/main/res/raw/sonido_*.wav).

Son tonos sintetizados (sin muestras de terceros, sin licencia que cumplir): ondas senoidales con un poco de
armónico, ataque suave para que no "truene" y caída exponencial como una campanita.

Uso (desde la raíz del proyecto):  python herramientas/generar_sonidos.py
Para cambiar un sonido, ajusta sus notas abajo y vuelve a ejecutar; el código de la app no cambia.
"""
import math
import struct
import wave
from pathlib import Path

FRECUENCIA_MUESTREO = 44100
VOLUMEN_MAXIMO = 0.55  # ~ -5 dBFS: suave, la app además lo reproduce a 70 %

# Notas (Hz)
C4, E4, G4 = 261.63, 329.63, 392.00
D5, E5, G5, B5 = 587.33, 659.25, 783.99, 987.77
C6, E6 = 1046.50, 1318.51


def nota(frecuencia, inicio, duracion, caida, volumen=1.0, campana=False):
    """Una nota: (inicio en s, duración en s). [caida] = constante de tiempo del decaimiento en s."""
    return (frecuencia, inicio, duracion, caida, volumen, campana)


SONIDOS = {
    # Éxito: dos notas que suben (mi → si), alegre y corto
    "sonido_exito": [nota(E5, 0.00, 0.16, 0.07), nota(B5, 0.09, 0.28, 0.10)],
    # Falta algo: dos toques iguales en tono medio, neutro (no regaña)
    "sonido_falta_algo": [nota(D5, 0.00, 0.09, 0.035, 0.9), nota(D5, 0.13, 0.09, 0.035, 0.9)],
    # Error: dos notas graves que bajan (sol → do), un poco más largo
    "sonido_error": [nota(G4, 0.00, 0.16, 0.08), nota(C4, 0.12, 0.30, 0.12)],
    # Aviso: un "ding" de campanita aguda con su resonancia
    "sonido_aviso": [nota(C6, 0.00, 0.60, 0.20, 0.8, campana=True), nota(E6, 0.00, 0.45, 0.12, 0.25)],
}


def sintetizar(notas):
    total = max(inicio + dur for _, inicio, dur, _, _, _ in notas) + 0.02
    muestras = [0.0] * int(total * FRECUENCIA_MUESTREO)
    ataque = 0.005  # 5 ms: evita el chasquido al empezar
    for frecuencia, inicio, duracion, caida, volumen, campana in notas:
        desde = int(inicio * FRECUENCIA_MUESTREO)
        n = int(duracion * FRECUENCIA_MUESTREO)
        for i in range(n):
            t = i / FRECUENCIA_MUESTREO
            envolvente = min(1.0, t / ataque) * math.exp(-t / caida)
            # Desvanecido final de 10 ms para que la nota no se corte en seco
            restante = duracion - t
            if restante < 0.01:
                envolvente *= restante / 0.01
            valor = math.sin(2 * math.pi * frecuencia * t) + 0.18 * math.sin(2 * math.pi * 2 * frecuencia * t)
            if campana:  # parcial inarmónico típico de una campana
                valor += 0.12 * math.sin(2 * math.pi * 2.76 * frecuencia * t) * math.exp(-t / (caida * 0.4))
            muestras[desde + i] += valor * envolvente * volumen
    pico = max(abs(m) for m in muestras) or 1.0
    return [m / pico * VOLUMEN_MAXIMO for m in muestras]


def guardar(ruta, muestras):
    with wave.open(str(ruta), "wb") as archivo:
        archivo.setnchannels(1)
        archivo.setsampwidth(2)
        archivo.setframerate(FRECUENCIA_MUESTREO)
        archivo.writeframes(b"".join(struct.pack("<h", int(m * 32767)) for m in muestras))


def main():
    raiz = Path(__file__).resolve().parent.parent
    destino = raiz / "app" / "src" / "main" / "res" / "raw"
    destino.mkdir(parents=True, exist_ok=True)
    for nombre, notas in SONIDOS.items():
        ruta = destino / f"{nombre}.wav"
        muestras = sintetizar(notas)
        guardar(ruta, muestras)
        print(f"{ruta.relative_to(raiz)}  ({len(muestras) / FRECUENCIA_MUESTREO:.2f} s, {ruta.stat().st_size // 1024} KB)")


if __name__ == "__main__":
    main()

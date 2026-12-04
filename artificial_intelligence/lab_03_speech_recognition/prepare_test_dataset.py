import argparse
import random
import shutil
from pathlib import Path

import librosa

BASE = Path(__file__).resolve().parent
DATASET = BASE.parent / "lab_01_speech_preprocessing" / "dataset"
TEST = BASE / "test"


def main():
    parser = argparse.ArgumentParser(
        description="Отложить WAV-файлы до подготовки данных и обучения")
    parser.add_argument("--per-class", type=int, default=10)
    parser.add_argument("--move", action="store_true",
                        help="Переместить выбранные файлы в test")
    args = parser.parse_args()
    if args.per_class <= 0:
        parser.error("--per-class должен быть положительным")
    if TEST.exists() and any(TEST.iterdir()):
        parser.error("Папка test уже содержит данные; повторный отбор запрещен")

    rng = random.Random(42)
    selected = []
    for label in ("bed", "cat", "happy"):
        candidates = sorted((DATASET / label).glob("*.wav"))
        rng.shuffle(candidates)
        chosen = []
        for path in candidates:
            signal, _ = librosa.load(path, sr=22050, mono=True)
            if len(signal) >= 22050:
                chosen.append(path)
            if len(chosen) == args.per_class:
                break
        if len(chosen) != args.per_class:
            raise ValueError(f"Недостаточно подходящих записей класса {label}")
        selected.extend(chosen)

    for path in selected:
        destination = TEST / path.parent.name / path.name
        print(f"{path} -> {destination}")
        if args.move:
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.move(str(path), str(destination))
    if args.move:
        print("Записи отложены. Повторно запустите prepare_dataset.py и train.py.")
    else:
        print("Предварительный просмотр. Для перемещения добавьте --move.")


if __name__ == "__main__":
    main()

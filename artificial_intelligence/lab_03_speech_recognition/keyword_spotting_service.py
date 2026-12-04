import argparse
import json
from pathlib import Path

import librosa
import numpy as np
import tensorflow as tf

BASE = Path(__file__).resolve().parent
TRAIN_DIR = BASE.parent / "lab_02_speech_training"
SAVED_MODEL_PATH = TRAIN_DIR / "model.h5"
RESULTS_PATH = TRAIN_DIR / "results.json"
DATA_PATH = BASE.parent / "lab_01_speech_preprocessing" / "data.json"
TEST_PATH = BASE / "test"
SAMPLES_TO_CONSIDER = 22050


class _Keyword_Spotting_Service:
    _instance = None

    def __init__(self):
        # Загружаем модель и фактический порядок классов из работы №2.
        if not SAVED_MODEL_PATH.exists() or not RESULTS_PATH.exists():
            raise FileNotFoundError("Сначала выполните train.py из лабораторной №2")
        with RESULTS_PATH.open(encoding="utf-8") as fp:
            self._mapping = json.load(fp)["mapping"]
        self.model = tf.keras.models.load_model(SAVED_MODEL_PATH, compile=False)
        if (len(self._mapping) != 3 or set(self._mapping) != {"bed", "cat", "happy"}
                or tuple(self.model.input_shape[1:]) != (44, 21, 1)
                or self.model.output_shape[-1] != len(self._mapping)):
            raise ValueError("Модель или список классов несовместимы с работой №2")

    def preprocess(self, file_path, num_mfcc=21, n_fft=2048, hop_length=512):
        # Как в работе №1: моно, 22050 Гц, первая секунда записи.
        signal, sample_rate = librosa.load(file_path, sr=22050, mono=True)
        if len(signal) < SAMPLES_TO_CONSIDER:
            raise ValueError("Длительность записи меньше одной секунды")
        signal = signal[:SAMPLES_TO_CONSIDER]
        MFCCs = librosa.feature.mfcc(
            y=signal, sr=sample_rate, n_mfcc=num_mfcc,
            n_fft=n_fft, hop_length=hop_length)
        return MFCCs.T.astype(np.float32)

    def predict_with_confidence(self, file_path):
        # Преобразуем матрицу MFCC в четырехмерный вход CNN.
        MFCCs = self.preprocess(file_path)
        MFCCs = MFCCs[np.newaxis, ..., np.newaxis]
        predictions = self.model.predict(MFCCs, verbose=0)[0]
        index = int(np.argmax(predictions))
        return self._mapping[index], float(predictions[index])

    def predict(self, file_path):
        return self.predict_with_confidence(file_path)[0]


def Keyword_Spotting_Service():
    # Создаем только один экземпляр сервиса.
    if _Keyword_Spotting_Service._instance is None:
        _Keyword_Spotting_Service._instance = _Keyword_Spotting_Service()
    return _Keyword_Spotting_Service._instance


def evaluate(service, test_path):
    # Для честной финальной проверки исключаем записи из data.json.
    if not DATA_PATH.exists():
        raise FileNotFoundError("Для проверки независимости нужен data.json работы №1")
    with DATA_PATH.open(encoding="utf-8") as fp:
        data = json.load(fp)
    used_names = {(Path(p.replace(chr(92), "/")).parent.name,
                   Path(p.replace(chr(92), "/")).name) for p in data["files"]}
    files = sorted(p for p in test_path.rglob("*")
                   if p.is_file() and p.suffix.lower() == ".wav")
    if not files:
        raise FileNotFoundError("В папке test нет WAV-файлов")
    records = []
    skipped = []
    for path in files:
        expected = path.parent.name
        if expected not in service._mapping:
            expected = path.stem.split("_", 1)[0].lower()
        if expected not in service._mapping:
            raise ValueError(f"Неизвестный класс файла: {path}")
        if (expected, path.name) in used_names:
            raise ValueError(f"Файл {path.name} найден в data.json. "
                             "Подготовьте независимый набор и переобучите модель.")
        try:
            predicted, confidence = service.predict_with_confidence(path)
        except ValueError as exc:
            skipped.append({"file": str(path.relative_to(test_path)), "reason": str(exc)})
            print(f"{path.name}: пропуск ({exc})")
            continue
        records.append({"file": str(path.relative_to(test_path)),
                        "expected": expected, "predicted": predicted,
                        "confidence": confidence, "correct": expected == predicted})
        print(f"{path.name}: ожидается {expected}, распознано {predicted} "
              f"({confidence:.2%})")
    if not records:
        raise ValueError("Нет пригодных записей для проверки")
    correct = sum(row["correct"] for row in records)
    result = {"total": len(records), "correct": correct,
              "accuracy": correct / len(records), "skipped": skipped,
              "predictions": records}
    with (BASE / "recognition_results.json").open("w", encoding="utf-8") as fp:
        json.dump(result, fp, ensure_ascii=False, indent=2)
    print(f"Точность: {correct}/{len(records)} ({result['accuracy']:.2%})")
    return result


def main():
    parser = argparse.ArgumentParser(description="Распознавание слов bed, cat, happy")
    parser.add_argument("files", nargs="*", type=Path, help="Пути к WAV-файлам")
    parser.add_argument("--test-dir", type=Path, default=TEST_PATH)
    args = parser.parse_args()
    kss = Keyword_Spotting_Service()
    if args.files:
        for path in args.files:
            keyword, confidence = kss.predict_with_confidence(path)
            print(f"{path}: {keyword} ({confidence:.2%})")
    else:
        evaluate(kss, args.test_dir)


if __name__ == "__main__":
    main()

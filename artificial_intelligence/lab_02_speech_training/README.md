# Лабораторная работа № 2

**Реализация модели искусственной нейронной сети с помощью TensorFlow.**

## Запуск (Python 3.11, PyCharm или терминал)

Из корневой папки репозитория:

```bash
python -m pip install -r artificial_intelligence/lab_01_speech_preprocessing/requirements.txt
python -m pip install -r artificial_intelligence/lab_02_speech_training/requirements.txt
python artificial_intelligence/lab_01_speech_preprocessing/prepare_dataset.py
python artificial_intelligence/lab_02_speech_training/train.py
```

Если data.json уже получен в первой работе, повторно запускать prepare_dataset.py не нужно.
В PyCharm можно открыть train.py и выбрать Run. Пути вычисляются относительно файла программы.
Для лабораторной №3 необходимо заранее выделить независимые аудиозаписи согласно методичке и не включать их в обучающий набор.

## Параметры

- Вход: матрица MFCC 44 × 21 × 1 из первой лабораторной.
- Выборки: 60% обучение, 20% валидация, 20% тест; стратификация, seed=42.
- CNN: три сверточных блока по 32 фильтра, BatchNormalization, MaxPooling2D; Dense(64), Dropout(0.3), Dense(3, softmax).
- Adam, learning rate 0.00015, 35 эпох максимум, batch size 28, patience 3.
- Loss: sparse_categorical_crossentropy; метрика accuracy.

Число выходов исправлено с 7 в листинге методички на 3 по числу реальных классов. Dropout действительно включен в модель. Разделение 60/20/20 соответствует описанию первой лабораторной (в приложении №2 получается 64/16/20).

## Результаты после запуска

- model.h5 — обученная модель для лабораторной №3;
- history.png — графики точности и потерь;
- model_summary.txt — таблица параметров сети;
- results.json — фактические размеры выборок, точность, потери, история обучения и порядок классов.

Сгенерированные файлы не коммитятся. Порядок классов берется из mapping, а не задается вручную.

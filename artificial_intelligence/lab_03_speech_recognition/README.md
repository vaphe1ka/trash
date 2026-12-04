# Лабораторная работа № 3

**Система распознавания аудиоданных.**

Цель: получение начальных знаний по распознаванию аудиоданных с помощью ИНС.

Программа реализует класс `_Keyword_Spotting_Service`, методы `preprocess`, `predict` и фабричную функцию `Keyword_Spotting_Service` по методичке (стр. 41–47, листинг на стр. 52).

## Запуск

Выполняйте команды из корня репозитория в том же окружении Python 3.11, что и для работ №1 и №2.

```bash
python -m pip install -r artificial_intelligence/lab_03_speech_recognition/requirements.txt
```

Если независимые записи уже отложены до подготовки данных и обучения, поместите их в `lab_03_speech_recognition/test/bed`, `test/cat`, `test/happy`, сохранив исходные имена файлов.

Иначе сначала отложите 30 подходящих записей (по 10 на класс). Команда без `--move` только показывает выбор. Команда с `--move` физически перемещает файлы **в локальной копии репозитория**, сохраняя исходные имена; не коммитьте удаления исходных аудиофайлов.

```bash
python artificial_intelligence/lab_03_speech_recognition/prepare_test_dataset.py
python artificial_intelligence/lab_03_speech_recognition/prepare_test_dataset.py --move
python artificial_intelligence/lab_01_speech_preprocessing/prepare_dataset.py
python artificial_intelligence/lab_02_speech_training/train.py
```

Повторное формирование data.json и обучение обязательны, если тестовые записи ранее входили в исходный dataset. Если модель уже обучалась на независимом наборе, повторять обучение не нужно.

## Распознавание

```bash
python artificial_intelligence/lab_03_speech_recognition/keyword_spotting_service.py
```

Без аргументов программа проверяет папку test, выводит ожидаемое и предсказанное слово, вероятность и итоговую точность. Результаты сохраняются в `recognition_results.json`.

Для отдельного WAV-файла:

```bash
python artificial_intelligence/lab_03_speech_recognition/keyword_spotting_service.py "path/to/audio.wav"
```

В PyCharm можно запустить keyword_spotting_service.py через Run; при отсутствии аргументов используется папка test рядом с программой.

## Принцип работы

- Загружается model.h5 из лабораторной №2 и mapping из results.json.
- Аудио преобразуется в моно, 22050 Гц, берется первая секунда.
- Рассчитывается 21 MFCC (n_fft=2048, hop_length=512); форма входа CNN — (1, 44, 21, 1).
- Выбирается класс с максимальной вероятностью (bed, cat или happy).
- При тестировании сравниваются прогнозы с правильными метками.

В отличие от листинга методички, порядок классов берется из результатов обучения; записи короче секунды явно отклоняются. Для финальной проверки выполняется проверка пересечения имен файлов и классов с data.json. Она не доказывает независимость переименованных или дублированных записей, поэтому отбор необходимо делать до обучения.

Фактические показатели точности формируются только после запуска с обученной моделью. Модель и результаты не включены в Git.

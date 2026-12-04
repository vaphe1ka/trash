import json
from pathlib import Path

import matplotlib
matplotlib.use('Agg')
import matplotlib.pyplot as plt
import numpy as np
import tensorflow as tf
from sklearn.model_selection import train_test_split

BASE = Path(__file__).resolve().parent
DATA_PATH = BASE.parent / 'lab_01_speech_preprocessing' / 'data.json'
SAVED_MODEL_PATH = BASE / 'model.h5'
EPOCHS = 35
BATCH_SIZE = 28
PATIENCE = 3
LEARNING_RATE = 0.00015
SEED = 42


def load_data(data_path):
    # Загрузка признаков и меток из первой работы.
    if not data_path.exists():
        raise FileNotFoundError('Сначала запустите prepare_dataset.py в лабораторной №1')
    with data_path.open(encoding='utf-8') as fp:
        data = json.load(fp)
    X = np.asarray(data['MFCCs'], dtype=np.float32)
    y = np.asarray(data['labels'], dtype=np.int64)
    mapping = data['mapping']
    if (X.ndim != 3 or len(X) != len(y) or X.shape[1:] != (44, 21)
            or len(mapping) != 3 or set(mapping) != {'bed', 'cat', 'happy'}
            or set(y) != set(range(len(mapping))) or not np.isfinite(X).all()):
        raise ValueError('Некорректные данные лабораторной №1')
    return X, y, mapping


def prepare_dataset(X, y, test_size=0.2, validation_size=0.2):
    # Разделение на 60% / 20% / 20% с сохранением долей классов.
    X_train, X_test, y_train, y_test = train_test_split(
        X, y, test_size=test_size, random_state=SEED, stratify=y)
    X_train, X_val, y_train, y_val = train_test_split(
        X_train, y_train, test_size=validation_size / (1 - test_size),
        random_state=SEED, stratify=y_train)
    return (X_train[..., np.newaxis], y_train,
            X_val[..., np.newaxis], y_val, X_test[..., np.newaxis], y_test)


def build_model(input_shape, num_classes):
    # Три сверточных блока по листингу методички.
    model = tf.keras.Sequential([tf.keras.Input(shape=input_shape)])
    for kernel, pool in [((3, 3), (3, 3)), ((3, 3), (3, 3)),
                         ((2, 2), (2, 2))]:
        model.add(tf.keras.layers.Conv2D(
            32, kernel, activation='relu',
            kernel_regularizer=tf.keras.regularizers.l2(0.001)))
        model.add(tf.keras.layers.BatchNormalization())
        model.add(tf.keras.layers.MaxPooling2D(
            pool, strides=(2, 2), padding='same'))
    model.add(tf.keras.layers.Flatten())
    model.add(tf.keras.layers.Dense(64, activation='relu'))
    model.add(tf.keras.layers.Dropout(0.3))
    # Число выходов соответствует числу классов.
    model.add(tf.keras.layers.Dense(num_classes, activation='softmax'))
    model.compile(optimizer=tf.keras.optimizers.Adam(LEARNING_RATE),
                  loss='sparse_categorical_crossentropy', metrics=['accuracy'])
    return model


def train(model, X_train, y_train, X_val, y_val):
    # Остановка при отсутствии улучшения точности обучения.
    early_stop = tf.keras.callbacks.EarlyStopping(
        monitor='accuracy', min_delta=0.001, patience=PATIENCE,
        restore_best_weights=True)
    return model.fit(X_train, y_train, epochs=EPOCHS, batch_size=BATCH_SIZE,
                     validation_data=(X_val, y_val), callbacks=[early_stop])


def plot_history(history):
    # Графики точности и потерь для двух выборок.
    fig, axes = plt.subplots(2, 1, figsize=(8, 7))
    epochs = range(1, len(history.history['loss']) + 1)
    for ax, metric in zip(axes, ('accuracy', 'loss')):
        ax.plot(epochs, history.history[metric], label=metric)
        ax.plot(epochs, history.history['val_' + metric], label='val_' + metric)
        ax.set_ylabel(metric)
        ax.set_xlabel('Epoch')
        ax.legend()
        ax.grid(alpha=0.25)
    fig.tight_layout()
    fig.savefig(BASE / 'history.png', dpi=180)
    plt.close(fig)


def main():
    tf.keras.utils.set_random_seed(SEED)
    X, y, mapping = load_data(DATA_PATH)
    X_train, y_train, X_val, y_val, X_test, y_test = prepare_dataset(X, y)
    model = build_model(X_train.shape[1:], len(mapping))
    model.summary()
    with (BASE / 'model_summary.txt').open('w', encoding='utf-8') as fp:
        model.summary(print_fn=lambda line: fp.write(line + '\n'))
    history = train(model, X_train, y_train, X_val, y_val)
    plot_history(history)
    test_loss, test_acc = model.evaluate(X_test, y_test, verbose=0)
    print(f'Test loss: {test_loss:.4f}; test accuracy: {test_acc:.2%}')
    model.save(SAVED_MODEL_PATH)
    # Сохранение результатов и порядка классов для отчета и работы №3.
    result = {'mapping': mapping, 'train': len(y_train), 'validation': len(y_val),
              'test': len(y_test), 'parameters': model.count_params(),
              'test_loss': float(test_loss), 'test_accuracy': float(test_acc),
              'history': {k: [float(v) for v in values]
                          for k, values in history.history.items()}}
    with (BASE / 'results.json').open('w', encoding='utf-8') as fp:
        json.dump(result, fp, indent=2, ensure_ascii=False)


if __name__ == '__main__':
    main()

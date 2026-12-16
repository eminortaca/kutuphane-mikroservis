package com.kutuphane.bookservice.config;

import com.kutuphane.bookservice.entity.Book;
import com.kutuphane.bookservice.repository.BookRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

// Uygulama açıldığında örnek kitap kataloğunu ISBN bazlı tekillikle (idempotent) yükler.
// Mevcut veritabanında ilk 6 kitap varsa silmeden yalnızca eksik olan yeni kitapları tamamlar.
@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final BookRepository bookRepository;

    @Override
    public void run(String... args) {
        List<Book> sampleBooks = List.of(
                // İlk 6 kitap (mevcut ID 1..6 uyumluluğu için sırası ve ISBN'leri korunur)
                new Book(null, "Suç ve Ceza", "Fyodor Dostoyevski", "978-975-07-1938-7", "Roman", 1866, 4, 4),
                new Book(null, "1984", "George Orwell", "978-975-07-1853-3", "Distopya", 1949, 5, 5),
                new Book(null, "Kürk Mantolu Madonna", "Sabahattin Ali", "978-975-363-802-9", "Roman", 1943, 3, 3),
                new Book(null, "Simyacı", "Paulo Coelho", "978-975-07-2643-9", "Felsefe", 1988, 3, 3),
                new Book(null, "Clean Code", "Robert C. Martin", "978-0-13-235088-4", "Yazılım", 2008, 2, 2),
                new Book(null, "Sapiens", "Yuval Noah Harari", "978-605-09-2311-7", "Tarih", 2011, 4, 4),

                // Roman (10 yeni)
                new Book(null, "Sefiller", "Victor Hugo", "978-975-07-4101-1", "Roman", 1862, 4, 4),
                new Book(null, "Karamazov Kardeşler", "Fyodor Dostoyevski", "978-975-07-4102-8", "Roman", 1880, 3, 3),
                new Book(null, "Anna Karenina", "Lev Tolstoy", "978-975-07-4103-5", "Roman", 1877, 3, 3),
                new Book(null, "Tutunamayanlar", "Oğuz Atay", "978-975-470-011-4", "Roman", 1972, 2, 2),
                new Book(null, "Saatleri Ayarlama Enstitüsü", "Ahmet Hamdi Tanpınar", "978-975-995-001-9", "Roman", 1961, 4, 4),
                new Book(null, "İnce Memed 1", "Yaşar Kemal", "978-975-08-0714-5", "Roman", 1955, 5, 5),
                new Book(null, "Serenad", "Zülfü Livaneli", "978-605-09-0012-5", "Roman", 2011, 4, 4),
                new Book(null, "Yüzyıllık Yalnızlık", "Gabriel Garcia Marquez", "978-975-07-4104-2", "Roman", 1967, 3, 3),
                new Book(null, "Satranç", "Stefan Zweig", "978-605-360-611-6", "Roman", 1942, 6, 6),
                new Book(null, "Dönüşüm", "Franz Kafka", "978-605-360-932-2", "Roman", 1915, 5, 5),

                // Distopya (5 yeni)
                new Book(null, "Cesur Yeni Dünya", "Aldous Huxley", "978-975-6902-16-5", "Distopya", 1932, 4, 4),
                new Book(null, "Fahrenheit 451", "Ray Bradbury", "978-605-375-781-8", "Distopya", 1953, 4, 4),
                new Book(null, "Hayvan Çiftliği", "George Orwell", "978-975-07-1939-4", "Distopya", 1945, 5, 5),
                new Book(null, "Damızlık Kızın Öyküsü", "Margaret Atwood", "978-605-111-101-8", "Distopya", 1985, 3, 3),
                new Book(null, "Otomatik Portakal", "Anthony Burgess", "978-605-360-721-2", "Distopya", 1962, 3, 3),

                // Bilim Kurgu (6 yeni)
                new Book(null, "Dune", "Frank Herbert", "978-605-375-479-4", "Bilim Kurgu", 1965, 4, 4),
                new Book(null, "Vakıf", "Isaac Asimov", "978-605-375-635-4", "Bilim Kurgu", 1951, 3, 3),
                new Book(null, "Ben, Robot", "Isaac Asimov", "978-605-375-636-1", "Bilim Kurgu", 1950, 4, 4),
                new Book(null, "Otostopçunun Galaksi Rehberi", "Douglas Adams", "978-605-375-111-3", "Bilim Kurgu", 1979, 4, 4),
                new Book(null, "Marslı", "Andy Weir", "978-605-375-480-0", "Bilim Kurgu", 2011, 3, 3),
                new Book(null, "Üç Cisim Problemi", "Cixin Liu", "978-605-375-481-7", "Bilim Kurgu", 2008, 3, 3),

                // Yazılım (6 yeni)
                new Book(null, "Effective Java", "Joshua Bloch", "978-0-13-468599-1", "Yazılım", 2018, 3, 3),
                new Book(null, "Designing Data-Intensive Applications", "Martin Kleppmann", "978-1-4493-7332-0", "Yazılım", 2017, 2, 2),
                new Book(null, "Refactoring", "Martin Fowler", "978-0-13-475759-9", "Yazılım", 2018, 3, 3),
                new Book(null, "The Pragmatic Programmer", "David Thomas & Andrew Hunt", "978-0-13-595705-9", "Yazılım", 2019, 3, 3),
                new Book(null, "Domain-Driven Design", "Eric Evans", "978-0-321-12521-7", "Yazılım", 2003, 2, 2),
                new Book(null, "Microservices Patterns", "Chris Richardson", "978-1-61729-454-9", "Yazılım", 2018, 3, 3),

                // Felsefe (5 yeni)
                new Book(null, "Sofie'nin Dünyası", "Jostein Gaarder", "978-975-533-147-8", "Felsefe", 1991, 4, 4),
                new Book(null, "Devlet", "Platon", "978-975-458-717-3", "Felsefe", 2006, 4, 4),
                new Book(null, "Kendime Düşünceler", "Marcus Aurelius", "978-605-295-401-0", "Felsefe", 2018, 5, 5),
                new Book(null, "Böyle Buyurdu Zerdüşt", "Friedrich Nietzsche", "978-605-360-291-0", "Felsefe", 1883, 3, 3),
                new Book(null, "Yabancı", "Albert Camus", "978-975-07-4105-9", "Felsefe", 1942, 4, 4),

                // Psikoloji (4 yeni)
                new Book(null, "İnsanın Anlam Arayışı", "Viktor E. Frankl", "978-975-21-0985-8", "Psikoloji", 1946, 5, 5),
                new Book(null, "Hızlı ve Yavaş Düşünme", "Daniel Kahneman", "978-605-5245-81-8", "Psikoloji", 2011, 3, 3),
                new Book(null, "Bilinçaltının Gücü", "Joseph Murphy", "978-605-142-501-6", "Psikoloji", 1963, 4, 4),
                new Book(null, "Akış", "Mihaly Csikszentmihalyi", "978-605-171-601-5", "Psikoloji", 1990, 3, 3),

                // Tarih (4 yeni)
                new Book(null, "Nutuk", "Mustafa Kemal Atatürk", "978-975-16-1902-0", "Tarih", 1927, 6, 6),
                new Book(null, "Tüfek, Mikrop ve Çelik", "Jared Diamond", "978-975-403-271-0", "Tarih", 1997, 3, 3),
                new Book(null, "Homo Deus", "Yuval Noah Harari", "978-605-09-3962-0", "Tarih", 2015, 4, 4),
                new Book(null, "Kısa Osmanlı Tarihi", "Halil İnalcık", "978-605-4052-88-2", "Tarih", 2009, 4, 4),

                // Bilim (4 yeni)
                new Book(null, "Kozmos", "Carl Sagan", "978-975-21-0783-0", "Bilim", 1980, 4, 4),
                new Book(null, "Zamanın Kısa Tarihi", "Stephen Hawking", "978-975-995-491-8", "Bilim", 1988, 4, 4),
                new Book(null, "Gen Bencildir", "Richard Dawkins", "978-975-403-411-0", "Bilim", 1976, 3, 3),
                new Book(null, "Her Şeyin Kısa Tarihi", "Bill Bryson", "978-605-311-101-6", "Bilim", 2003, 3, 3),

                // Polisiye (3 yeni)
                new Book(null, "Doğu Ekspresinde Cinayet", "Agatha Christie", "978-975-21-0512-6", "Polisiye", 1934, 4, 4),
                new Book(null, "Sherlock Holmes: Kızıl Dosya", "Arthur Conan Doyle", "978-605-360-851-6", "Polisiye", 1887, 4, 4),
                new Book(null, "Beyoğlu Rapsodisi", "Ahmet Ümit", "978-975-08-1901-8", "Polisiye", 2003, 3, 3),

                // Biyografi & Kişisel Gelişim (3 yeni)
                new Book(null, "Steve Jobs", "Walter Isaacson", "978-605-09-0421-5", "Biyografi", 2011, 3, 3),
                new Book(null, "Atomik Alışkanlıklar", "James Clear", "978-605-198-101-7", "Kişisel Gelişim", 2018, 5, 5),
                new Book(null, "Derin Çalışma", "Cal Newport", "978-605-7924-11-7", "Kişisel Gelişim", 2016, 4, 4)
        );

        List<Book> missingBooks = sampleBooks.stream()
                .filter(book -> !bookRepository.existsByIsbnIgnoreCase(book.getIsbn()))
                .toList();

        if (!missingBooks.isEmpty()) {
            bookRepository.saveAll(missingBooks);
            log.info("Başlangıç kataloğu güncellendi: {} yeni kitap eklendi (toplam: {}).",
                    missingBooks.size(), bookRepository.count());
        }
    }
}

package com.MuslimMedia.ans.youtube;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class IslamicContentCatalog {
    private static final List<Entry> ENTRIES = Collections.unmodifiableList(Arrays.asList(
            new Entry("تلاوات القرآن الكريم", "تلاوات القرآن الكريم مرتلة"),
            new Entry("تلاوات الحرمين", "تلاوات الحرمين الشريفين"),
            new Entry("Quranicaudio", "Quranicaudio recitations"),
            new Entry("Quranpedia", "Quranpedia القرآن الكريم"),
            new Entry("دروس الشيخ ابن باز", "دروس الشيخ عبدالعزيز بن باز"),
            new Entry("دروس الشيخ ابن عثيمين", "دروس الشيخ محمد بن صالح العثيمين"),
            new Entry("دروس الشيخ صالح الفوزان", "دروس الشيخ صالح الفوزان"),
            new Entry("دروس الشيخ عبدالرزاق البدر", "دروس الشيخ عبدالرزاق البدر"),
            new Entry("دروس الكويت", "دروس إسلامية الكويت"),
            new Entry("دروس الشيخ خالد السبت", "دروس الشيخ خالد السبت"),
            new Entry("دروس الشيخ صالح العصيمي", "دروس الشيخ صالح العصيمي"),
            new Entry("دروس الشيخ سعد الشثري", "دروس الشيخ سعد الشثري")
    ));

    private IslamicContentCatalog() {
    }

    public static List<Entry> entries() {
        return ENTRIES;
    }

    public static final class Entry {
        private final String name;
        private final String searchQuery;

        private Entry(String name, String searchQuery) {
            this.name = name;
            this.searchQuery = searchQuery;
        }

        public String getName() {
            return name;
        }

        public String getSearchQuery() {
            return searchQuery;
        }
    }
}

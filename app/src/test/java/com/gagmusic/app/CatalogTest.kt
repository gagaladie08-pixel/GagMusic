package com.gagmusic.app

import com.gagmusic.app.data.*
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    private val mb1 = "11111111-1111-1111-1111-111111111111"
    private val mb2 = "22222222-2222-2222-2222-222222222222"
    private fun track(id: String, artist: String = "Artiste synthétique", album: String = "Édition originale", albumId: Long = 1, number: Int = 1) =
        Track(id, "Titre $id", artist, album, albumId, "Artiste synthétique", 65000, 1, 2020, number, "$id.flac", 100, "audio/flac")

    @Test fun collaborationsProduceOneArtistCardPerParticipantAndKeepTheOriginalCredit() {
        val songs = listOf(track("1", "Ariana Grande/Iggy Azalea"), track("2", "Ariana Grande/Nicki Minaj"), track("3", "Ariana Grande"))
        val groups = artistGroups(songs)
        assertEquals(3, groups.size)
        assertEquals(3, groups.first { it.name == "Ariana Grande" }.tracks.size)
        assertEquals("Ariana Grande/Iggy Azalea", songs.first().artist)
    }
    @Test fun groupsAndPunctuationAreNotBlindlySplit() {
        listOf("AC/DC", "Earth, Wind & Fire", "Tyler, the Creator", "Simon & Garfunkel", "A/B", "An Unknown/Group With Spaces").forEach { name ->
            assertEquals(name, listOf(name), ArtistCredits.parse(name).map { it.name })
        }
    }
    @Test fun featuringAndExplicitMultiValueCreditsAreRecognized() {
        assertEquals(listOf("A", "B"), ArtistCredits.parse("A feat. B").map { it.name })
        assertEquals(listOf("A", "B"), ArtistCredits.parse("A\u0000B;A").map { it.name })
        assertEquals(listOf("A", "B"), ArtistCredits.parse("A & B", setOf("a", "b")).map { it.name })
    }
    @Test fun structuredAndManualCreditsOverrideInferencesWithoutChangingTags() {
        val song = track("1", "Ambiguous & Name").copy(credits = listOf(ArtistCredit("A"), ArtistCredit("B")))
        assertEquals(2, artistGroups(listOf(song)).size)
        val choices = CatalogChoices(artists = mapOf("1" to listOf(ArtistCredit("Actual Band"))))
        assertEquals(listOf("Actual Band"), artistGroups(listOf(song), choices).map { it.name })
        assertEquals("Ambiguous & Name", song.artist)
    }
    /**
     * This test used to require two cards for one spelling, which is exactly the defect the
     * user reported as duplicate artists ("Aya Nakamura" 48 tracks and "Aya Nakamura" 5).
     * The card is now unique; what still matters is that an ambiguous identity never silently
     * adopts a biography that may belong to the other artist.
     */
    @Test fun oneNameGivesOneCardAndAnAmbiguousIdentityDoesNotAdoptAnOldProfile() {
        val one = track("1").copy(credits = listOf(ArtistCredit("Same", mb1)))
        val two = track("2").copy(credits = listOf(ArtistCredit("Same", mb2)))
        val groups = artistGroups(listOf(one, two))
        assertEquals(1, groups.size)
        assertEquals(2, groups.single().tracks.size)
        assertFalse("two ids cannot be called certain", groups.single().inheritLegacy)
        assertTrue("the ambiguity is exposed", groups.single().ambiguousMbid)
        // Both ids are kept, most frequent first, so the biography lookup can be re-chosen.
        assertEquals(setOf(mb1, mb2), groups.single().ids.toSet())
    }
    @Test fun aUniqueNativeArtistIdReusesTheSingleNameProfileButNeverACollectiveProfile() {
        val song = track("1").copy(credits = listOf(ArtistCredit("Singer", mb1)))
        val group = artistGroups(listOf(song)).single()
        val old = ArtistNote("User text", portrait = "file:///chosen.jpg")
        assertEquals(old, artistNote(group, LocalData(artists = mapOf("singer" to old))))
        assertEquals(ArtistNote(), artistNote(group, LocalData(artists = mapOf("singer/guest" to old))))
    }
    @Test fun oneMissingIdCanJoinAnUnambiguousKnownArtist() {
        val songs = listOf(track("1", "Singer").copy(credits = listOf(ArtistCredit("Singer", mb1))), track("2", "Singer"))
        assertEquals(2, artistGroups(songs).single().tracks.size)
    }
    @Test fun countsUseUniqueAdmissibleFilesAndBothNumericSortDirectionsHaveStableNameTies() {
        val a = ArtistGroup("a", "Alpha", listOf(track("1")))
        val b = ArtistGroup("b", "Beta", listOf(track("2"), track("3")))
        val c = ArtistGroup("c", "Charlie", listOf(track("4")))
        assertEquals(listOf("b", "a", "c"), sortCatalog(listOf(c, b, a), CatalogSort.MOST_TRACKS, { it.name }, { it.tracks.size }).map { it.id })
        assertEquals(listOf("a", "c", "b"), sortCatalog(listOf(c, b, a), CatalogSort.FEWEST_TRACKS, { it.name }, { it.tracks.size }).map { it.id })
        assertEquals(1, artistGroups(listOf(track("1"), track("1"), track("unknown").copy(durationMs = 0), track("short").copy(durationMs = 59999))).single().tracks.size)
    }
    @Test fun anIncompleteAlbumIsNotGuessedToBeASingleOrAnEp() {
        // A named file with one track is a single — "type à préciser" on twelve rows was a fact
        // the catalogue already had — and the kind menu still overrides that in both directions.
        // A file with no album title is not called a single on that basis (see the unknown-album
        // test: the kind is UNKNOWN there).
        assertEquals(ReleaseKind.SINGLE, albumGroups(listOf(track("1", album = "Titre 1"))).single().kind)
        assertEquals(ReleaseKind.SINGLE, albumGroups(listOf(track("1", album = "Autre - Single"))).single().kind)
        assertEquals(ReleaseKind.UNKNOWN, albumGroups(listOf(track("1", album = "Film Soundtrack"))).single().kind)
        assertEquals(ReleaseKind.EP, albumGroups(listOf(track("1").copy(releaseKind = ReleaseKind.EP))).single().kind)
        assertEquals(ReleaseKind.MIXTAPE, ReleaseKind.fromTag("album;mixtape/street"))
    }
    @Test fun sameNameAndSameMainArtistNowMergeWhileADifferentTitleStillDoesNot() {
        // A deluxe suffix is packaging, not a title: it is the same release.
        assertEquals(1, albumGroups(listOf(track("1"), track("2", album = "Édition originale (Deluxe)", albumId = 2))).size)
        // A live is another record and keeps its own row.
        assertEquals(2, albumGroups(listOf(track("1"), track("2", album = "Édition originale (Live)", albumId = 2))).size)
        // Same title, same main artist, two album ids: one release. This is the rule the reader
        // asked for, and it is what "Séparer les éditions" exists to undo.
        assertEquals(1, albumGroups(listOf(track("1"), track("2", albumId = 2))).size)
    }
    @Test fun nativeReleaseGroupIdsIdentifyEditionsWithoutNetworkAndManualSeparationIsRespected() {
        val songs = listOf(track("1").copy(releaseGroupId = mb1), track("2", albumId = 2).copy(releaseGroupId = mb1))
        val group = albumGroups(songs).single()
        assertEquals(2, group.editions.size); assertTrue(group.automaticFamily)
        assertEquals(2, albumGroups(songs, CatalogChoices(separated = setOf(songs.first().albumKey))).size)
    }
    @Test fun explicitEditionFamiliesCanUniteDifferentNamesWithoutLosingFilesOrVariants() {
        val songs = listOf(track("a", album = "Original", number = 2), track("b", album = "Original", number = 1), track("c", album = "Completely different edition", albumId = 2))
        val family = AlbumFamily("family:test", songs.map { it.albumKey }.toSet(), songs.first().albumKey)
        val group = albumGroups(songs, CatalogChoices(families = mapOf(family.id to family))).single()
        assertEquals(listOf("b", "a", "c"), group.tracks.map { it.id })
        assertEquals(2, group.editions.size); assertEquals(3, group.editions.sumOf { it.tracks.size })
    }
    @Test fun nativeRecordingIdentityDeduplicatesOnlyMatchingPerformances() {
        val one = track("1").copy(recordingId = mb1)
        val copy = track("2", albumId = 2).copy(title = one.title, recordingId = mb1)
        val live = copy.copy(id = "3", title = "${one.title} (Live)")
        val songs = listOf(one, copy, live).map { it.copy(releaseGroupId = mb2) }
        val group = albumGroups(songs).single()
        assertEquals(listOf("1", "3"), group.tracks.map { it.id })
        assertEquals(3, group.editions.sumOf { it.tracks.size })
    }
    @Test fun sameTitleAndDurationWithoutRecordingEvidenceDoNotEraseDifferentFiles() {
        val one = track("1")
        val other = track("2", albumId = 2).copy(title = one.title)
        assertFalse(sameRecording(one, other, CatalogChoices()))
        assertTrue(sameRecording(one, other, CatalogChoices(recordings = mapOf("1" to "chosen", "2" to "chosen"))))
    }
    @Test fun aManualDistinctChoiceOverridesIncorrectNativeRecordingTags() {
        val one = track("1").copy(recordingId = mb1)
        val other = one.copy(id = "2")
        assertTrue(sameRecording(one, other, CatalogChoices()))
        assertFalse(sameRecording(one, other, CatalogChoices(recordings = mapOf("2" to "distinct:chosen"))))
    }
    @Test fun representativeEditionChangesNameAndCoverButNotTheOriginalTrackOrder() {
        val one = track("1")
        val two = track("2", album = "Deluxe", albumId = 2)
        val family = AlbumFamily("family:test", setOf(one.albumKey, two.albumKey), one.albumKey, two.albumKey)
        val group = albumGroups(listOf(one, two), CatalogChoices(families = mapOf(family.id to family))).single()
        assertEquals("Deluxe", group.name); assertEquals(two.artwork, group.artwork)
        assertEquals(listOf("1", "2"), group.tracks.map { it.id })
    }
    @Test fun overlappingManualFamiliesAreRejectedWithoutDiscardingTheOldOne() {
        val first = AlbumFamily("a", setOf("1", "2"), "1")
        try { validateFamily(AlbumFamily("b", setOf("2", "3"), "2"), CatalogChoices(families = mapOf("a" to first))); fail("overlap") } catch (_: IllegalArgumentException) { }
    }
    @Test fun incompatibleEditionTypesRemainUnknownUntilAnExplicitChoice() {
        val songs = listOf(track("1").copy(releaseGroupId = mb1, releaseKind = ReleaseKind.ALBUM), track("2", albumId = 2).copy(releaseGroupId = mb1, releaseKind = ReleaseKind.EP))
        val group = albumGroups(songs).single(); assertEquals(ReleaseKind.UNKNOWN, group.kind)
        assertEquals(ReleaseKind.ALBUM, albumGroups(songs, CatalogChoices(kinds = mapOf(group.id to ReleaseKind.ALBUM))).single().kind)
    }
    @Test fun theFameAndMonsterUseTheRequestedFamilyEvenWithDifferentNativeReleaseGroupsAndTypes() {
        val one = track("original", artist = "Lady Gaga", album = "The Fame", number = 1).copy(albumArtist = "Lady Gaga", releaseGroupId = mb1, releaseKind = ReleaseKind.ALBUM, recordingId = mb1, year = 2008)
        val second = one.copy(id = "second", title = "Second song", number = 2, recordingId = mb2)
        val copy = one.copy(id = "copy", album = "The Fame Monster", albumId = 2, releaseGroupId = mb2, releaseKind = ReleaseKind.EP, year = 2009)
        val extra = copy.copy(id = "extra", title = "New song", number = 2, recordingId = "")
        val live = copy.copy(id = "live", title = "${one.title} (Live)", number = 3)
        val source = listOf(copy, live, extra, second, one)
        val group = albumGroups(source).single()
        assertEquals("The Fame", group.name); assertEquals(one.editionKey, group.originalId); assertEquals(2008, group.year)
        assertEquals(listOf("original", "second", "extra", "live"), group.tracks.map { it.id })
        assertEquals(5, group.editions.sumOf { it.tracks.size }); assertEquals(ReleaseKind.ALBUM, group.kind)
        assertTrue(group.automaticFamily); assertTrue(group.groupingReason.contains("explicitement demandée"))
        assertEquals(2, albumGroups(source, CatalogChoices(separated = setOf(one.editionKey))).size)
    }
    @Test fun futureNostalgiaAndBothCommonMoonlightNameFormsUseOneRequestedCardWithoutNeedingAnApi() {
        for (name in listOf("Future Nostalgia — Moonlight Edition", "Future Nostalgia (The Moonlight Edition)")) {
            val original = track("one", artist = "Dua Lipa", album = "Future Nostalgia").copy(albumArtist = "Dua Lipa")
            val extra = original.copy(id = "extra", album = name, albumId = 2)
            val group = albumGroups(listOf(extra, original)).single()
            assertEquals("Future Nostalgia", group.name); assertEquals(2, group.tracks.size)
            assertEquals(ReleaseKind.ALBUM, group.kind)
        }
    }
    @Test fun requestedNamesDoNotMergeCoversOtherArtistsSinglesOrConflictingAlbumArtistIdentities() {
        val original = track("1", album = "The Fame").copy(albumArtist = "Lady Gaga")
        val cover = original.copy(id = "2", album = "The Fame Monster", albumId = 2, albumArtist = "Another artist")
        assertEquals(2, albumGroups(listOf(original, cover)).size)
        val single = cover.copy(albumArtist = "Lady Gaga", releaseKind = ReleaseKind.SINGLE)
        assertEquals(2, albumGroups(listOf(original, single)).size)
        val namesakeOne = original.copy(albumCredits = listOf(ArtistCredit("Lady Gaga", mb1)))
        val namesakeTwo = cover.copy(albumArtist = "Lady Gaga", albumCredits = listOf(ArtistCredit("Lady Gaga", mb2)))
        assertEquals(2, albumGroups(listOf(namesakeOne, namesakeTwo)).size)
    }
    @Test fun identicalReleaseGroupTagsDoNotOverrideAContradictoryAlbumArtist() {
        val one = track("1").copy(releaseGroupId = mb1, albumArtist = "First")
        val two = one.copy(id = "2", albumId = 2, albumArtist = "Second")
        assertEquals(2, albumGroups(listOf(one, two)).size)
    }
    @Test fun aDeluxeEditionIsTheSameTitleWhileLiveAndRemixesAreNot() {
        val one = track("1").copy(recordingId = mb1)
        val copy = one.copy(id = "2", albumId = 2, album = "${one.album} (Deluxe Edition)")
        // Same base title, same main artist: one release, and the edition part does not rename it.
        val group = albumGroups(listOf(copy, one)).single()
        // The card keeps the original title: the suffix was packaging, not a name.
        assertEquals(one.album, group.name)
        // Both copies carry the same native recording id, so the same take is listed once.
        assertEquals(1, group.tracks.size)
        assertEquals(2, group.editions.size)
        // A live and a remix are different titles, so they stay different releases.
        assertEquals(2, albumGroups(listOf(one, copy.copy(album = "${one.album} (Live)"))).size)
        assertEquals(2, albumGroups(listOf(one, copy.copy(album = "${one.album} (Remixes)"))).size)
    }
    @Test fun twoNativeReleasesSharingOneAndroidAlbumIdAreStillIdentifiableEditions() {
        val one = track("1").copy(releaseId = mb1, releaseGroupId = mb1)
        val two = one.copy(id = "2", releaseId = mb2)
        val group = albumGroups(listOf(one, two)).single()
        assertEquals(2, group.editions.size); assertNotEquals(one.editionKey, two.editionKey)
        assertEquals(one.albumKey, two.albumKey) // Existing v4 cover associations have not been renamed.
        assertTrue(group.containsTrack("2"))
    }
    @Test fun aNativeAlbumArtistGroupsCollaborationsWithoutRewritingTheOriginalCreditsOrCoverKeys() {
        val one = track("1", artist = "One feat. Two").copy(albumArtist = "One feat. Two", nativeAlbumArtist = "One")
        val two = one.copy(id = "2", artist = "One", albumArtist = "One", displayCover = "file:///old-cover.jpg")
        val group = albumGroups(listOf(one, two)).single()
        assertEquals(1, group.editions.size); assertEquals("One", group.artist)
        assertEquals("file:///old-cover.jpg", group.artwork)
        assertEquals("1:one feat. two", one.albumKey); assertEquals("One feat. Two", one.artist)
    }
    @Test fun unknownAlbumsAreNotAllCombinedIntoOneInventedRelease() {
        // Two different files that both say "Album inconnu" are two records: the title proves
        // nothing there, so the new "same title" rule must not touch them.
        val one = track("1", album = "Album inconnu")
        assertEquals(2, albumGroups(listOf(one, one.copy(id = "2"))).size)
        // Two different files that share the nameless title stay two records: the title proves
        // nothing, and only their own Android album id may unite them.
        assertEquals(2, albumGroups(listOf(one, one.copy(id = "2", number = 2))).size)
        // A file that names no album is never called a single on that basis.
        assertEquals(ReleaseKind.UNKNOWN, albumGroups(listOf(one)).single().kind)
    }

    @Test fun aSavedRepresentativeChoiceAndANewNativeEditionKeepOneStableGroupId() {
        val one = track("1").copy(releaseGroupId = mb1, albumCredits = listOf(ArtistCredit("Artiste synthétique", mb2)))
        val two = one.copy(id = "2", albumId = 2)
        val before = albumGroups(listOf(one, two)).single()
        val family = AlbumFamily(before.id, setOf(one.editionKey, two.editionKey), one.editionKey, two.editionKey)
        val third = one.copy(id = "3", albumId = 3, albumCredits = emptyList())
        val after = albumGroups(listOf(one, two, third), CatalogChoices(families = mapOf(family.id to family))).single()
        assertEquals(before.id, after.id); assertEquals(3, after.editions.size)
        assertEquals(two.editionKey, after.representativeId)
    }

    @Test fun contradictoryNativeAlbumArtistsCannotBeCollapsedInsideTheSameAndroidAlbumId() {
        val one = track("1").copy(albumCredits = listOf(ArtistCredit("Artiste synthétique", mb1)))
        val two = one.copy(id = "2", albumCredits = listOf(ArtistCredit("Artiste synthétique", mb2)))
        assertEquals(2, albumGroups(listOf(one, two)).size)
    }
    @Test fun matchingRecordingsCanReuseStructuredCreditsAcrossDifferentTextualSeparators() {
        val one = track("1", artist = "One/Two").copy(recordingId = mb1)
        val two = one.copy(id = "2", artist = "One feat. Two", credits = listOf(ArtistCredit("One"), ArtistCredit("Two")))
        assertTrue(sameRecording(one, two, CatalogChoices()))
    }

    // -- Splitting a credit that the old parser left whole (the "Beyoncé, J Balvin" card) --

    @Test fun commaSeparatedCreditsBecomeTwoArtistsInsteadOfOneCard() {
        assertEquals(listOf("Beyoncé", "J Balvin"), ArtistCredits.parse("Beyoncé, J Balvin").map { it.name })
        val groups = artistGroups(listOf(track("1", "Beyoncé, J Balvin"), track("2", "Beyoncé")))
        assertEquals(listOf("Beyoncé", "J Balvin"), groups.map { it.name })
        assertEquals(2, groups.first { it.name == "Beyoncé" }.tracks.size)
    }

    @Test fun ampersandSplitsWithoutNeedingAPreExistingArtistList() {
        assertEquals(listOf("Aya Nakamura", "Leto"), ArtistCredits.parse("Aya Nakamura & Leto").map { it.name })
    }

    @Test fun protectedNamesKeepTheirCommaAmpersandAndSlash() {
        listOf(
            "Earth, Wind & Fire", "Tyler, the Creator", "Simon & Garfunkel", "Crosby, Stills & Nash",
            "AC/DC", "Hall & Oates", "T & Sugah", "Miles & Miles", "Kool & the Gang",
        ).forEach { name ->
            assertEquals("failed for $name", listOf(name), ArtistCredits.parse(name).map { it.name })
        }
    }

    @Test fun xIsOnlyAJoinWhenOneSideIsAKnownArtist() {
        assertEquals(listOf("Malcolm X"), ArtistCredits.parse("Malcolm X").map { it.name })
        assertEquals(listOf("X Ambassadors"), ArtistCredits.parse("X Ambassadors").map { it.name })
        assertEquals(listOf("Aya Nakamura", "Leto"), ArtistCredits.parse("Aya Nakamura x Leto", setOf("aya nakamura", "leto")).map { it.name })
    }

    @Test fun singleLetterNamesAreNotSplit() {
        assertEquals(listOf("A, B"), ArtistCredits.parse("A, B").map { it.name })
    }

    @Test fun repairedTextFeedsTheArtistIndexInOneGo() {
        // The exact bytes a tagger writes when it labels UTF-8 as Latin-1.
        val broken = String("Beyonc\u00e9".toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        assertEquals("Beyonc\u00c3\u00a9", broken)
        val fixed = com.gagmusic.app.data.TextEncoding.repair(broken)
        assertEquals("Beyoncé", fixed)
        val groups = artistGroups(listOf(track("1", fixed), track("2", "Beyoncé, J Balvin")))
        assertEquals(listOf("Beyoncé", "J Balvin"), groups.map { it.name })
        assertFalse(groups.any { it.name.contains("\u00c3") })
    }


    @Test fun duetsWithoutAlbumArtistStayOnOneRecord() {
        val tracks = listOf(
            track("a", artist = "Artiste Principal", album = "Bande originale", number = 1),
            track("b", artist = "Artiste Principal feat. Invitée", album = "Bande originale", number = 2),
            track("c", artist = "Artiste Principal feat. Autre", album = "Bande originale", number = 3),
        )
        val album = albumGroups(tracks.map { it.copy(albumArtist = "") }).single()
        org.junit.Assert.assertEquals("Artiste Principal", album.artist)
        org.junit.Assert.assertEquals(listOf("a", "b", "c"), album.tracks.map { it.id })
    }

    @Test fun singleAndWithoutDialogueSuffixesDoNotSplitARecord() {
        listOf("Piste" to "PISTE - Single", "Film Soundtrack" to "Film Soundtrack (Without Dialogue)").forEach { (plain, suffixed) ->
            val tracks = listOf(
                track("a", artist = "Artiste Principal", album = plain, albumId = 1),
                track("b", artist = "Artiste Principal feat. Invitée", album = suffixed, albumId = 2),
            ).map { it.copy(albumArtist = "") }
            org.junit.Assert.assertEquals(1, albumGroups(tracks).size)
        }
    }

    @Test fun aSlashFollowedByASpaceSeparatesArtistsAndKeepsTheRecordTogether() {
        assertEquals(listOf("Rihanna", "Drake"), ArtistCredits.parse("Rihanna/ Drake").map { it.name })
        val tracks = listOf(
            track("a", artist = "Rihanna", album = "ANTI (Deluxe)", number = 1),
            track("b", artist = "Rihanna/ Drake", album = "ANTI (Deluxe)", number = 2),
        ).map { it.copy(albumArtist = "") }
        assertEquals("Rihanna", albumGroups(tracks).single().artist)
    }
    @Test fun japanVersionJoinsItsAlbumAndADeluxeTitleSongIsNotASingle() {
        assertEquals(1, albumGroups(listOf(track("1", album = "Disque"), track("2", album = "Disque (Japan Version)", albumId = 2))).size)
        assertEquals(ReleaseKind.UNKNOWN, albumGroups(listOf(track("1", album = "Titre 1 (Deluxe)"))).single().kind)
    }

    @Test fun completePlatinumAndEditedEditionsJoinTheirAlbum() {
        listOf("(Complete Edition)", "[Platinum Edition]", "(Edited)").forEach { suffix ->
            assertEquals(suffix, 1, albumGroups(listOf(track("1", album = "Disque"), track("2", album = "Disque $suffix", albumId = 2))).size)
        }
    }
}

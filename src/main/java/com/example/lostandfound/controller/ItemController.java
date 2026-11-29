package com.example.lostandfound.controller;

import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.firebase.cloud.FirestoreClient;
import com.example.lostandfound.model.Item;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/api/items")
public class ItemController {

    // POST: Save a lost/found item to Firestore
    @PostMapping
    public String addItem(@RequestBody Item item) throws ExecutionException, InterruptedException {
        Firestore dbFirestore = FirestoreClient.getFirestore();
        dbFirestore.collection("items").document(item.getID()).set(item);
        return "Item saved successfully!";
    }

    // GET: Retrieve all items from Firestore
    @GetMapping("/admin/items") //defined route for admin database viewing
    public List<Item> getAdminItems(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) throws ExecutionException, InterruptedException {

        Firestore dbFirestore = FirestoreClient.getFirestore();
        List<Item> itemList = new ArrayList<>();

        ApiFuture<QuerySnapshot> future = dbFirestore.collection("items").get();
        List<QueryDocumentSnapshot> documents = future.get().getDocuments();

        for (QueryDocumentSnapshot document : documents) {
            Item item = document.toObject(Item.class);
            if (item == null) {
                continue;
            }

            // Ensure Firestore document ID is set on the item using setID()
            if (item.getID() == null || item.getID().isBlank()) {
                item.setID(document.getId());
            }

            //Filter by status
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase(item.getStatus())) {
                continue;
            }

            
            // Filter by keyword across description, category, location, and foundername (removed item.getTitle())
            if (keyword != null && !keyword.isBlank()) {
                String lowerKeyword = keyword.toLowerCase();
                boolean matchesDesc = item.getDescription() != null && item.getDescription().toLowerCase().contains(lowerKeyword);
                boolean matchesCategory = item.getCategory() != null && item.getCategory().toLowerCase().contains(lowerKeyword);
                boolean matchesLocation = item.getLocation() != null && item.getLocation().toLowerCase().contains(lowerKeyword);
                boolean matchesFounder = item.getFoundername() != null && item.getFoundername().toLowerCase().contains(lowerKeyword);
                if (!matchesDesc && !matchesCategory && !matchesLocation && !matchesFounder) {
                    continue;
                }
            }

        itemList.add(item);
    }

    return itemList;
}

    // DELETE endpoint to remove a single resolved item from Firestore by ID
    @DeleteMapping("/admin/items/{id}")
    public ResponseEntity<String> resolveSingleItem(@PathVariable String id) throws ExecutionException, InterruptedException {
        if (id == null || id.isBlank()) {
            return ResponseEntity.badRequest().body("Item ID is required.");
        }
        Firestore dbFirestore = FirestoreClient.getFirestore();
        dbFirestore.collection("items").document(id).delete().get();
        return ResponseEntity.ok("Item resolved and removed from database.");
    }

    // DELETE endpoint to remove both a matched Lost item and Found item from Firestore
    @DeleteMapping("/admin/matches/resolve")
    public ResponseEntity<String> resolveMatchedPair(
            @RequestParam String lostId,
            @RequestParam String foundId) throws ExecutionException, InterruptedException {
        if (lostId == null || lostId.isBlank() || foundId == null || foundId.isBlank()) {
            return ResponseEntity.badRequest().body("Both lostId and foundId are required.");
        }
        Firestore dbFirestore = FirestoreClient.getFirestore();
        dbFirestore.collection("items").document(lostId).delete().get(); // Delete the matched Lost item
        dbFirestore.collection("items").document(foundId).delete().get(); // Delete the matched Found item
        return ResponseEntity.ok("Matched Lost and Found items resolved and removed from database.");
    }

    //GET endpoint to pair Lost items with matching Found items for the Admin Match filter
    @GetMapping("/admin/matches")
    public List<MatchGroup> getMatchedItems(
            @RequestParam(required = false) String keyword) throws ExecutionException, InterruptedException {

        Firestore dbFirestore = FirestoreClient.getFirestore();
        ApiFuture<QuerySnapshot> future = dbFirestore.collection("items").get();
        List<QueryDocumentSnapshot> documents = future.get().getDocuments();

        List<Item> lostItems = new ArrayList<>();
        List<Item> foundItems = new ArrayList<>();

        // Separate records into Lost and Found buckets and attach Firestore IDs
        for (QueryDocumentSnapshot document : documents) {
            Item item = document.toObject(Item.class);
            if (item == null) {
                continue;
            }
            if (item.getID() == null || item.getID().isBlank()) {
                item.setID(document.getId());
            }

            if ("Lost".equalsIgnoreCase(item.getStatus())) {
                lostItems.add(item);
            } else if ("Found".equalsIgnoreCase(item.getStatus())) {
                foundItems.add(item);
            }
        }

        List<MatchGroup> matches = new ArrayList<>();
        String lowerKeyword = (keyword != null && !keyword.isBlank()) ? keyword.toLowerCase().trim() : null;

        // Compare every Lost item against every Found item for matching descriptors
        for (Item lost : lostItems) {
            for (Item found : foundItems) {
                if (!isPotentialMatch(lost, found)) {
                    continue;
                }

                // Apply optional keyword search across either side of the matched pair
                if (lowerKeyword != null && !matchesKeyword(lost, lowerKeyword) && !matchesKeyword(found, lowerKeyword)) {
                    continue;
                }

                int score = calculateMatchScore(lost, found);
                matches.add(new MatchGroup(lost, found, score));
            }
        }

        // Sort highest-scoring pairs first
        matches.sort((a, b) -> Integer.compare(b.getScore(), a.getScore()));
        return matches;
    }

    // helper to require matching category and color (plus compatible size when both are provided)
    private boolean isPotentialMatch(Item lost, Item found) {
        boolean sameCategory = lost.getCategory() != null && !lost.getCategory().isBlank()
                && lost.getCategory().equalsIgnoreCase(found.getCategory());
        boolean sameColor = lost.getColor() != null && !lost.getColor().isBlank()
                && lost.getColor().equalsIgnoreCase(found.getColor());

        if (!sameCategory || !sameColor) {
            return false;
        }

        if (lost.getSize() != null && !lost.getSize().isBlank()
                && found.getSize() != null && !found.getSize().isBlank()
                && !lost.getSize().equalsIgnoreCase(found.getSize())) {
            return false;
        }

        return true;
    }

    // helper to score match strength based on location and size agreement
    private int calculateMatchScore(Item lost, Item found) {
        int score = 2;
        if (lost.getLocation() != null && !lost.getLocation().isBlank()
                && lost.getLocation().equalsIgnoreCase(found.getLocation())) {
            score += 2;
        }
        if (lost.getSize() != null && !lost.getSize().isBlank()
                && lost.getSize().equalsIgnoreCase(found.getSize())) {
            score += 1;
        }
        return score;
    }

    //  helper to check keyword matches on an Item across relevant fields
    private boolean matchesKeyword(Item item, String lowerKeyword) {
        return (item.getDescription() != null && item.getDescription().toLowerCase().contains(lowerKeyword))
                || (item.getCategory() != null && item.getCategory().toLowerCase().contains(lowerKeyword))
                || (item.getLocation() != null && item.getLocation().toLowerCase().contains(lowerKeyword))
                || (item.getFoundername() != null && item.getFoundername().toLowerCase().contains(lowerKeyword))
                || (item.getColor() != null && item.getColor().toLowerCase().contains(lowerKeyword));
    }

    // DTO class to group a matched Lost item, Found item, and match score together
    public static class MatchGroup {
        private Item lostItem;
        private Item foundItem;
        private int score;

        public MatchGroup() {}

        public MatchGroup(Item lostItem, Item foundItem, int score) {
            this.lostItem = lostItem;
            this.foundItem = foundItem;
            this.score = score;
        }

        public Item getLostItem() { return lostItem; }
        public void setLostItem(Item lostItem) { this.lostItem = lostItem; }

        public Item getFoundItem() { return foundItem; }
        public void setFoundItem(Item foundItem) { this.foundItem = foundItem; }

        public int getScore() { return score; }
        public void setScore(int score) { this.score = score; }
    }
    
}
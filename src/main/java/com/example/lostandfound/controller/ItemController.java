package com.example.lostandfound.controller;

import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.firebase.cloud.FirestoreClient;
import com.example.lostandfound.model.Item;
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
    
}
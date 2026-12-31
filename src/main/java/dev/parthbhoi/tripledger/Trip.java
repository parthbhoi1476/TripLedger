package dev.parthbhoi.tripledger;

import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "trips")
class Trip {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;

    @ElementCollection
    @CollectionTable(name = "trip_members", joinColumns = @JoinColumn(name = "trip_id"))
    @Column(name = "member_name")
    @OrderColumn(name = "position_in_trip")
    private List<String> members = new ArrayList<>();

    protected Trip() {}

    Trip(String name, List<String> members) {
        this.name = name;
        this.members.addAll(members);
    }

    Long id() { return id; }
    String name() { return name; }
    List<String> members() { return List.copyOf(members); }
}

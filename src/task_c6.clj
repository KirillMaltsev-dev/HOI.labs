(ns task-c6)

(def empty-map {:forward {} :backward {}})

(defn route
  "Add a directed route to the map"
  [route-map from to price tickets-num]
  (when (neg? price)
    (throw (IllegalArgumentException. "Ticket price must be non-negative")))
  (let [description {:price price
                     :tickets (ref tickets-num :validator #(and (integer? %) (<= 0 %)))}]
    (-> route-map
        (assoc-in [:forward from to] description)
        (assoc-in [:backward to from] description))))

(defn- build-path [previous from to]
  (loop [city to, path '()]
    (if (= city from)
      path
      (recur (previous city) (conj path city)))))

(defn- cheapest-path [forward from to]
  (loop [queue (sorted-set [0 from]), costs {from 0}, previous {}]
    (when-let [[price city :as current] (first queue)]
      (if (= city to)
        {:price price :path (build-path previous from to)}
        (let [[next-queue next-costs next-previous]
              (reduce-kv (fn [[queue costs previous :as state] neighbor route]
                           (let [candidate (+' price (:price route))
                                 known (get costs neighbor)]
                             (if (and (or (nil? known) (< candidate known))
                                      (pos? @(:tickets route)))
                               [(conj (cond-> queue
                                        (some? known) (disj [known neighbor]))
                                      [candidate neighbor])
                                (assoc costs neighbor candidate)
                                (assoc previous neighbor city)]
                               state)))
                         [(disj queue current) costs previous]
                         (get forward city {}))]
          (recur next-queue next-costs next-previous))))))

(defn book-tickets
  "Book the cheapest available trip atomically or return an error"
  ([route-map from to]
   (book-tickets route-map from to nil))
  ([{:keys [forward]} from to transaction-starts]
   (if (= from to)
     {:path '() :price 0}
     (dosync
       (when transaction-starts
         (swap! transaction-starts inc))
       (if-let [{:keys [path] :as booking} (cheapest-path forward from to)]
         (do
           ;; A retry searches again because another customer may have taken a ticket
           (doseq [[source destination] (partition 2 1 (cons from path))]
             (alter (get-in forward [source destination :tickets]) dec))
           booking)
         {:error :no-tickets})))))

(defn spec1 []
  (-> empty-map
      (route "City1" "Capital" 200 5)
      (route "Capital" "City1" 250 5)
      (route "City2" "Capital" 200 5)
      (route "Capital" "City2" 250 5)
      (route "City3" "Capital" 300 3)
      (route "Capital" "City3" 400 3)
      (route "City1" "Town1_X" 50 2)
      (route "Town1_X" "City1" 150 2)
      (route "Town1_X" "TownX_2" 50 2)
      (route "TownX_2" "Town1_X" 150 2)
      (route "TownX_2" "City2" 50 3)
      (route "City2" "TownX_2" 150 3)
      (route "City2" "Town2_3" 50 2)
      (route "Town2_3" "City2" 150 2)
      (route "Town2_3" "City3" 50 3)
      (route "City3" "Town2_3" 150 2)))

(defn booking-future
  ([route-map from to init-delay loop-delay]
   (booking-future route-map from to init-delay loop-delay nil))
  ([route-map from to init-delay loop-delay transaction-starts]
   (future
     (Thread/sleep (long init-delay))
     (loop [bookings []]
       (Thread/sleep (long loop-delay))
       (let [booking (book-tickets route-map from to transaction-starts)]
         (cond
           (:error booking) bookings
           (= from to) (conj bookings booking)
           :else (recur (conj bookings booking))))))))

(defn print-bookings [name bookings]
  (println (str name ":") (count bookings) "bookings")
  (doseq [{:keys [price path]} bookings]
    (println "price:" price "path:" path)))

(defn run []
  (let [route-map (spec1)
        transaction-starts (atom 0)
        customers [["City1" "City3" 0] ["City1" "City2" 5] ["City2" "City3" 10]]
        workers (mapv (fn [[from to delay]]
                        (booking-future route-map from to delay 20 transaction-starts))
                      customers)
        bookings (mapv deref workers)
        ;; Each customer makes one final attempt that finds no tickets
        transactions (+ (count customers) (reduce + (map count bookings)))]
    (doseq [[[from to] trips] (map vector customers bookings)]
      (print-bookings (str from "->" to) trips))
    (println "Transaction starts:" @transaction-starts)
    (println "Transaction restarts:" (- @transaction-starts transactions))))

(defn -main [& _]
  (try
    (run)
    (finally
      (shutdown-agents))))

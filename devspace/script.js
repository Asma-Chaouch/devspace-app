// Wait for the DOM to be fully loaded
document.addEventListener('DOMContentLoaded', () => {

    // --- Populate Data from Config ---
    function populateConfigData() {
        if (typeof PORTFOLIO_CONFIG === 'undefined') return;

        // Hero Section
        const heroTitle = document.getElementById('hero-title');
        if (heroTitle) {
            const titleText = `Hello, I'm ${PORTFOLIO_CONFIG.name}`;
            heroTitle.textContent = titleText;
            heroTitle.setAttribute('data-text', titleText);
        }

        const heroSubtitle = document.getElementById('hero-subtitle');
        if (heroSubtitle) {
            heroSubtitle.textContent = PORTFOLIO_CONFIG.heroSubtitle;
        }

        // About Section
        const aboutParagraphsContainer = document.getElementById('about-paragraphs');
        if (aboutParagraphsContainer && PORTFOLIO_CONFIG.aboutMeParagraphs) {
            aboutParagraphsContainer.innerHTML = '';
            PORTFOLIO_CONFIG.aboutMeParagraphs.forEach(text => {
                const p = document.createElement('p');
                p.innerHTML = text; // Using innerHTML to allow <strong> tags
                aboutParagraphsContainer.appendChild(p);
            });
        }

        const statsContainer = document.getElementById('about-stats');
        if (statsContainer && PORTFOLIO_CONFIG.stats) {
            statsContainer.innerHTML = '';
            PORTFOLIO_CONFIG.stats.forEach(stat => {
                const statItem = document.createElement('div');
                statItem.className = 'stat-item';
                statItem.innerHTML = `
                    <span class="stat-num">${stat.number}</span>
                    <span class="stat-label">${stat.label}</span>
                `;
                statsContainer.appendChild(statItem);
            });
        }

        // Profile Image
        const profilePic = document.getElementById('profile-pic');
        if (profilePic && PORTFOLIO_CONFIG.profileImage) {
            profilePic.src = PORTFOLIO_CONFIG.profileImage;
        }
    }

    populateConfigData();

    // --- Space Background Canvas (Stars Particle System) ---
    const canvas = document.getElementById('stars');
    const ctx = canvas.getContext('2d');
    
    let width, height;
    let stars = [];

    // Initialize canvas size
    function initCanvas() {
        width = window.innerWidth;
        height = window.innerHeight;
        canvas.width = width;
        canvas.height = height;
    }

    // Star Class
    class Star {
        constructor() {
            this.x = Math.random() * width;
            this.y = Math.random() * height;
            this.z = Math.random() * width;
            this.size = Math.random() * 1.5;
        }

        update() {
            // Move stars towards the viewer (giving a subtle space travel effect)
            this.z -= 0.5; // Speed of space travel
            if (this.z <= 0) {
                this.x = Math.random() * width;
                this.y = Math.random() * height;
                this.z = width;
            }
        }

        draw() {
            // Calculate perspective projection
            let x, y, s;
            const fov = 256; // Field of view effect
            x = (this.x - width / 2) * (fov / this.z) + width / 2;
            y = (this.y - height / 2) * (fov / this.z) + height / 2;
            s = this.size * (fov / this.z);

            ctx.beginPath();
            ctx.arc(x, y, s, 0, Math.PI * 2);
            // KodeKloud accents blended with white for stars
            const colorRNG = Math.random();
            if (colorRNG > 0.95) {
                ctx.fillStyle = "rgba(0, 229, 255, 0.8)"; // Cyan
            } else if (colorRNG > 0.9) {
                ctx.fillStyle = "rgba(178, 69, 255, 0.8)"; // Purple
            } else {
                ctx.fillStyle = "rgba(255, 255, 255, 0.6)";
            }
            
            ctx.fill();
        }
    }

    // Initialize stars array
    function initStars() {
        stars = [];
        const numStars = Math.floor(width / 3); // Density of stars depending on screen width
        for (let i = 0; i < numStars; i++) {
            stars.push(new Star());
        }
    }

    // Animation loop
    function animate() {
        // Clear canvas with a very transparent dark color to leave trails (optional, here we fully clear)
        ctx.clearRect(0, 0, width, height);
        
        for (let star of stars) {
            star.update();
            star.draw();
        }
        
        requestAnimationFrame(animate);
    }

    // Run setup
    initCanvas();
    initStars();
    animate();

    // Handle window resize
    window.addEventListener('resize', () => {
        initCanvas();
        initStars();
    });
});
